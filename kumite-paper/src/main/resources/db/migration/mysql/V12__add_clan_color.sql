-- The color of a clan's tag (a named text color such as "gold"); empty = the theme's accent color.
ALTER TABLE {prefix}clans ADD COLUMN color VARCHAR(16) NOT NULL DEFAULT '';
