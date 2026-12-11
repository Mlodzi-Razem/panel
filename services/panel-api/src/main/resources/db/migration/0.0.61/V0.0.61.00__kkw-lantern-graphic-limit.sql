-- 10 MB raw bytes: 4 * ceil(10000000 / 3) + 23 characters for the JPEG data URL prefix.
ALTER TABLE kkw_lantern_versions DROP CONSTRAINT kkw_lantern_versions_graphic_check;
ALTER TABLE kkw_lantern_versions ADD CONSTRAINT kkw_lantern_graphic_size_chk
    CHECK (char_length(graphic) <= 13333359);
