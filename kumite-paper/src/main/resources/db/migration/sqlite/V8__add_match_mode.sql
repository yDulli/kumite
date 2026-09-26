-- How the teams came about: 1v1, 2v2 (queue), party (party against party), split or ffa (inside a party).
ALTER TABLE {prefix}matches ADD COLUMN mode VARCHAR(16) NOT NULL DEFAULT '1v1';
