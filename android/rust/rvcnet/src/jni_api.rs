//! JNI-обвязка для Android: класс `app.rvc.net.RustNet`.

use crate::*;
use jni::errors::{Error, ThrowRuntimeExAndDefault};
use jni::objects::{JClass, JString};
use jni::sys::jlong;
use jni::EnvUnowned;

#[no_mangle]
pub extern "system" fn Java_app_rvc_net_RustNet_nativeFetch<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    request: JString<'local>,
) -> JString<'local> {
    env.with_env(|env| JString::from_str(env, fetch_json(&request.to_string())))
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_app_rvc_net_RustNet_nativeDelay<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    request: JString<'local>,
) -> jlong {
    env.with_env(|_| Ok::<_, Error>(delay_json(&request.to_string())))
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_app_rvc_net_RustNet_nativeTcpPing<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    request: JString<'local>,
) -> JString<'local> {
    env.with_env(|env| JString::from_str(env, tcp_ping_json(&request.to_string())))
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_app_rvc_net_RustNet_nativeIcmpPing<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    host: JString<'local>,
    timeout_ms: jlong,
) -> jlong {
    env.with_env(|_| Ok::<_, Error>(icmp_ping(&host.to_string(), timeout_ms)))
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_app_rvc_net_RustNet_nativeDoh<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    request: JString<'local>,
) -> JString<'local> {
    env.with_env(|env| JString::from_str(env, doh_json(&request.to_string())))
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_app_rvc_net_RustNet_nativeTrimGeo<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    src: JString<'local>,
    dst: JString<'local>,
    tags: JString<'local>,
) -> jlong {
    env.with_env(|_| Ok::<_, Error>(trim_geo(&src.to_string(), &dst.to_string(), &tags.to_string())))
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_app_rvc_net_RustNet_nativeGeoTags<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    src: JString<'local>,
) -> JString<'local> {
    env.with_env(|env| JString::from_str(env, geo_tags(&src.to_string())))
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_app_rvc_net_RustNet_nativeVersion<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
) -> JString<'local> {
    env.with_env(|env| JString::from_str(env, version()))
        .resolve::<ThrowRuntimeExAndDefault>()
}
