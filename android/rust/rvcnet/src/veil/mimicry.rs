//! Traffic mimicry shaping profiles matching core/internal/dpi/mimicry.

use std::time::Duration;

#[derive(Debug, Clone)]
pub struct MimicryShaper {
    buckets: &'static [usize],
    weights: &'static [u32],
    total_weight: u32,
    iat_us_lo: u64,
    iat_us_hi: u64,
}

impl MimicryShaper {
    pub fn from_name(name: &str) -> Option<Self> {
        match name.trim().to_ascii_lowercase().as_str() {
            "" | "none" => None,
            "browse" => Some(Self::build(&[96, 256, 512, 1280, 4096, 8192, 14336], &[20, 30, 20, 10, 10, 8, 2], 0, 8_000)),
            "video" => Some(Self::build(&[512, 1280, 4096, 8192, 14336, 16000], &[5, 15, 25, 30, 20, 5], 1_000, 12_000)),
            "messaging" => Some(Self::build(&[64, 128, 256, 512, 1024], &[40, 25, 15, 12, 8], 5_000, 60_000)),
            "search" => Some(Self::build(&[96, 256, 512, 1280, 4096, 8192], &[15, 25, 25, 15, 12, 8], 200, 5_000)),
            _ => None,
        }
    }

    fn build(
        buckets: &'static [usize],
        weights: &'static [u32],
        iat_us_lo: u64,
        iat_us_hi: u64,
    ) -> Self {
        let total_weight = weights.iter().sum();
        Self {
            buckets,
            weights,
            total_weight,
            iat_us_lo,
            iat_us_hi,
        }
    }

    pub fn pad_target(&self, current_len: usize) -> usize {
        let mut r = rand::random::<u32>() % self.total_weight;
        for (&b, &w) in self.buckets.iter().zip(self.weights.iter()) {
            if r < w {
                if b >= current_len {
                    return b;
                }
                break;
            }
            r -= w;
        }
        for &b in self.buckets {
            if b >= current_len {
                return b;
            }
        }
        current_len
    }

    pub fn next_delay(&self) -> Duration {
        if self.iat_us_hi <= self.iat_us_lo {
            return Duration::from_micros(self.iat_us_lo);
        }
        let span = self.iat_us_hi - self.iat_us_lo;
        let us = self.iat_us_lo + (rand::random::<u64>() % span);
        Duration::from_micros(us)
    }
}
