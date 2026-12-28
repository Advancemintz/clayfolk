//! Small deterministic random stream (SplitMix64). Each city owns one, so
//! results never depend on which thread runs it.
#[derive(Clone, Debug, serde::Serialize, serde::Deserialize)]
pub struct Rng(u64);

impl Rng {
    pub fn new(seed: u64, stream: u64) -> Self {
        let mut r = Rng(seed ^ stream.wrapping_mul(0xD6E8_FEB8_6659_FD93));
        r.draw();
        Rng(r.draw())
    }
    pub fn draw(&mut self) -> u64 {
        self.0 = self.0.wrapping_add(0x9E37_79B9_7F4A_7C15);
        let mut z = self.0;
        z = (z ^ (z >> 30)).wrapping_mul(0xBF58_476D_1CE4_E5B9);
        z = (z ^ (z >> 27)).wrapping_mul(0x94D0_49BB_1331_11EB);
        z ^ (z >> 31)
    }
    /// Uniform in `0..n`. `n` must be positive.
    pub fn below(&mut self, n: i64) -> i64 {
        ((self.draw() as u128 * n as u128) >> 64) as i64
    }
    pub fn percent(&mut self, p: i64) -> bool {
        self.below(100) < p
    }
    /// Random direction, scaled to `len`. Avoids sin/cos, whose results can
    /// differ between platforms.
    pub fn offset(&mut self, len: i64) -> (i64, i64) {
        loop {
            let (x, y) = (self.below(2001) - 1000, self.below(2001) - 1000);
            let d = x * x + y * y;
            if (10_000..=1_000_000).contains(&d) {
                let r = d.isqrt();
                return (x * len / r, y * len / r);
            }
        }
    }
}
