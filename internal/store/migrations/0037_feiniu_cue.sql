-- 仅飞牛分轨记录来源规格、校验版本和缺尾。原有列保存实际交付的单曲规格。
ALTER TABLE tracks ADD COLUMN cue TEXT NOT NULL DEFAULT '';

-- 起点或时长明确有误的单曲不进 tracks。仅记本次来源和文件规格的摘要。
CREATE TABLE cue_rejections (
    fingerprint TEXT PRIMARY KEY,
    reason TEXT NOT NULL
);
