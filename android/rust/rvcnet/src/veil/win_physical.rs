//! Physical NIC socket binding on Windows (`IP_UNICAST_IF` / `IPV6_UNICAST_IF`)
//! so in-process Veil carrier sockets bypass the Wintun adapter (`"RVC"`).

use socket2::{Domain, Protocol, Socket, Type};
use std::io;
use std::net::{SocketAddr, UdpSocket};
use std::time::Duration;
use tokio::net::TcpStream;

#[cfg(windows)]
mod imp {
    use std::collections::HashMap;
    use std::ffi::OsStr;
    use std::io;
    use std::os::windows::ffi::OsStrExt;
    use std::os::windows::io::AsRawSocket;
    use std::sync::Mutex;
    use std::time::{Duration, Instant};

    use windows_sys::Win32::NetworkManagement::IpHelper::{
        ConvertInterfaceAliasToLuid, FreeMibTable, GetIpForwardTable2, GetIpInterfaceEntry,
        MIB_IPFORWARD_ROW2, MIB_IPFORWARD_TABLE2, MIB_IPINTERFACE_ROW,
    };
    use windows_sys::Win32::NetworkManagement::Ndis::NET_LUID_LH;
    use windows_sys::Win32::Networking::WinSock::{
        setsockopt, AF_INET, AF_INET6, IPPROTO_IP, IPPROTO_IPV6, SOCKET,
    };

    const IP_UNICAST_IF: i32 = 31;
    const IPV6_UNICAST_IF: i32 = 31;

    struct CachedRoute {
        adapter: String,
        index: u32,
        expiry: Instant,
    }

    static CACHE: Mutex<Option<HashMap<u16, CachedRoute>>> = Mutex::new(None);

    fn adapter_luid(adapter_name: &str) -> u64 {
        if adapter_name.is_empty() {
            return 0;
        }
        let wide: Vec<u16> = OsStr::new(adapter_name)
            .encode_wide()
            .chain(std::iter::once(0))
            .collect();
        let mut luid = NET_LUID_LH { Value: 0 };
        let rc = unsafe { ConvertInterfaceAliasToLuid(wide.as_ptr(), &mut luid) };
        if rc == 0 {
            unsafe { luid.Value }
        } else {
            0
        }
    }

    fn default_route_interface(family: u16, skip_luid: u64) -> io::Result<u32> {
        let mut table: *mut MIB_IPFORWARD_TABLE2 = std::ptr::null_mut();
        let rc = unsafe { GetIpForwardTable2(family, &mut table) };
        if rc != 0 || table.is_null() {
            return Err(io::Error::other(format!(
                "GetIpForwardTable2({family}) failed: {rc}"
            )));
        }

        let mut best: Option<(u32, u32)> = None;
        unsafe {
            let count = (*table).NumEntries as usize;
            let rows_ptr = (*table).Table.as_ptr();
            let rows: &[MIB_IPFORWARD_ROW2] = std::slice::from_raw_parts(rows_ptr, count);
            for route in rows {
                if route.DestinationPrefix.PrefixLength != 0 {
                    continue;
                }
                let luid = route.InterfaceLuid.Value;
                if skip_luid != 0 && luid == skip_luid {
                    continue;
                }
                let mut iface: MIB_IPINTERFACE_ROW = std::mem::zeroed();
                iface.Family = family;
                iface.InterfaceLuid = route.InterfaceLuid;
                if GetIpInterfaceEntry(&mut iface) != 0 || !iface.Connected {
                    continue;
                }
                let metric = route.Metric.saturating_add(iface.Metric);
                if best.map_or(true, |(_, m)| metric < m) {
                    best = Some((route.InterfaceIndex, metric));
                }
            }
            FreeMibTable(table as *const _);
        }
        best.map(|(idx, _)| idx).ok_or_else(|| {
            io::Error::new(
                io::ErrorKind::NotFound,
                format!("no default physical route for family {family}"),
            )
        })
    }

    fn cached_physical_interface(family: u16, adapter: &str, force: bool) -> io::Result<u32> {
        let now = Instant::now();
        if !force {
            let guard = CACHE.lock().unwrap();
            if let Some(map) = guard.as_ref() {
                if let Some(entry) = map.get(&family) {
                    if entry.adapter == adapter && now < entry.expiry {
                        return Ok(entry.index);
                    }
                }
            }
        }
        let skip_luid = adapter_luid(adapter);
        let index = default_route_interface(family, skip_luid)?;
        let mut guard = CACHE.lock().unwrap();
        let map = guard.get_or_insert_with(HashMap::new);
        map.insert(
            family,
            CachedRoute {
                adapter: adapter.to_string(),
                index,
                expiry: now + Duration::from_secs(5),
            },
        );
        Ok(index)
    }

    pub fn bind_socket(sock: &socket2::Socket, is_v4: bool, adapter: &str) -> io::Result<()> {
        if adapter.is_empty() {
            return Ok(());
        }
        let (family, level, opt) = if is_v4 {
            (AF_INET, IPPROTO_IP, IP_UNICAST_IF)
        } else {
            (AF_INET6, IPPROTO_IPV6, IPV6_UNICAST_IF)
        };
        let raw = sock.as_raw_socket() as SOCKET;
        let apply = |force: bool| -> io::Result<()> {
            let index = cached_physical_interface(family, adapter, force)?;
            let val: u32 = if is_v4 { index.to_be() } else { index };
            let rc = unsafe {
                setsockopt(
                    raw,
                    level,
                    opt,
                    &val as *const u32 as *const u8,
                    std::mem::size_of::<u32>() as i32,
                )
            };
            if rc != 0 {
                return Err(io::Error::last_os_error());
            }
            Ok(())
        };
        if apply(false).is_err() {
            apply(true)?;
        }
        Ok(())
    }
}

#[cfg(not(windows))]
mod imp {
    use std::io;
    pub fn bind_socket(_sock: &socket2::Socket, _is_v4: bool, _adapter: &str) -> io::Result<()> {
        Ok(())
    }
}

pub async fn connect_tcp(
    addr: &str,
    timeout: Duration,
    adapter: Option<&str>,
) -> io::Result<TcpStream> {
    let addrs: Vec<SocketAddr> = tokio::time::timeout(timeout, tokio::net::lookup_host(addr))
        .await
        .map_err(|_| io::Error::new(io::ErrorKind::TimedOut, "dns lookup timed out"))??
        .collect();
    if addrs.is_empty() {
        return Err(io::Error::new(
            io::ErrorKind::AddrNotAvailable,
            format!("no addresses resolved for {addr}"),
        ));
    }

    let mut last_err = None;
    for target in addrs {
        match connect_one(target, timeout, adapter).await {
            Ok(stream) => return Ok(stream),
            Err(e) => last_err = Some(e),
        }
    }
    Err(last_err.unwrap_or_else(|| io::Error::other("tcp connect failed")))
}

async fn connect_one(
    target: SocketAddr,
    timeout: Duration,
    adapter: Option<&str>,
) -> io::Result<TcpStream> {
    let domain = if target.is_ipv4() {
        Domain::IPV4
    } else {
        Domain::IPV6
    };
    let sock = Socket::new(domain, Type::STREAM, Some(Protocol::TCP))?;
    let _ = sock.set_tcp_nodelay(true);
    sock.set_nonblocking(true)?;
    if let Some(adp) = adapter {
        let _ = imp::bind_socket(&sock, target.is_ipv4(), adp);
    }
    match sock.connect(&target.into()) {
        Ok(()) => {}
        Err(e) if is_in_progress(&e) => {}
        Err(e) => return Err(e),
    }
    let std_stream: std::net::TcpStream = sock.into();
    let stream = TcpStream::from_std(std_stream)?;
    tokio::time::timeout(timeout, stream.writable())
        .await
        .map_err(|_| io::Error::new(io::ErrorKind::TimedOut, "tcp connect timed out"))??;
    if let Some(err) = stream.take_error()? {
        return Err(err);
    }
    Ok(stream)
}

#[inline]
fn is_in_progress(e: &io::Error) -> bool {
    if e.kind() == io::ErrorKind::WouldBlock {
        return true;
    }
    #[cfg(unix)]
    if matches!(e.raw_os_error(), Some(115) | Some(36)) {
        return true;
    }
    #[cfg(windows)]
    if e.raw_os_error() == Some(10035) || e.raw_os_error() == Some(10036) {
        // WSAEWOULDBLOCK / WSAEINPROGRESS
        return true;
    }
    false
}

pub fn bind_udp_for(target: SocketAddr, adapter: Option<&str>) -> io::Result<UdpSocket> {
    let (domain, bind_addr): (Domain, SocketAddr) = if target.is_ipv4() {
        (Domain::IPV4, "0.0.0.0:0".parse().unwrap())
    } else {
        (Domain::IPV6, "[::]:0".parse().unwrap())
    };
    let sock = Socket::new(domain, Type::DGRAM, Some(Protocol::UDP))?;
    sock.set_nonblocking(true)?;
    if let Some(adp) = adapter {
        let _ = imp::bind_socket(&sock, target.is_ipv4(), adp);
    }
    sock.bind(&bind_addr.into())?;
    Ok(sock.into())
}
