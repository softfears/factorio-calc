-- One project keeps a factory on every planet: the open one in plan and layout, the rest here.
ALTER TABLE project ADD COLUMN other_factories JSONB NOT NULL DEFAULT '[]';
