//! Kilns. Plain clay cannot take the heat, so a kiln is built of umber, a clay from the land under the map. A town
//! that has enough builds one. From then on what it shapes is baked: its soldiers fight better, rain does not slow
//! them or its giants, and a blast does less to its wall.
use super::*;
use super::goods::Good;

impl City {
    /// Once a day: builds a kiln as soon as there is umber enough.
    pub(super) fn kiln_day(&mut self, cfg: &Config) {
        let k = &cfg.kilns;
        if self.kiln.is_some() || k.umber == 0 || self.stage < k.stage || self.marching || !self.goods.take(Good::Umber, k.umber) {
            return;
        }
        self.kiln = Some(self.now);
        self.news.push(News::Kiln { city: self.id });
    }

    /// What a town's soldiers are worth, in percent, for what its kiln does for them.
    pub(super) fn baked(&self, cfg: &Config, skill: i64) -> i64 {
        if self.kiln.is_some() { skill * cfg.kilns.soldier_percent / 100 } else { skill }
    }

    /// For trying things out: umber enough for a kiln, and a day to build it in.
    pub(crate) fn grant_kiln(&mut self, cfg: &Config) {
        self.goods.add(Good::Umber, cfg.kilns.umber);
        self.stage = self.stage.max(cfg.kilns.stage);
        self.kiln_day(cfg);
    }
}
