-- Kit room layouts: the player's own item arrangement (kit items plus items from the kit room) as Paper item bytes.
-- NULL for ordinary layouts, which only store the order of the kit's items.
ALTER TABLE {prefix}kit_layouts ADD COLUMN items MEDIUMBLOB NULL;
