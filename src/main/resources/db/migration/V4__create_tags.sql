CREATE TABLE tags (
    id           uuid         NOT NULL,
    workspace_id uuid         NOT NULL,
    name         varchar(50)  NOT NULL,
    color        varchar(7),
    created_at   timestamptz  NOT NULL,
    updated_at   timestamptz  NOT NULL,
    CONSTRAINT pk_tags PRIMARY KEY (id),
    CONSTRAINT uq_tags_id_workspace UNIQUE (id, workspace_id),
    CONSTRAINT fk_tags_workspace FOREIGN KEY (workspace_id) REFERENCES workspaces (id),
    CONSTRAINT ck_tags_name_not_blank CHECK (name ~ '\S'),
    CONSTRAINT ck_tags_color CHECK (color IS NULL OR color ~ '^#[0-9A-F]{6}$')
);

CREATE UNIQUE INDEX uq_tags_workspace_name ON tags (workspace_id, lower(name));
