CREATE TABLE projects (
    id           uuid          NOT NULL,
    workspace_id uuid          NOT NULL,
    name         varchar(120)  NOT NULL,
    description  varchar(1000),
    status       varchar(20)   NOT NULL,
    created_at   timestamptz   NOT NULL,
    updated_at   timestamptz   NOT NULL,
    CONSTRAINT pk_projects PRIMARY KEY (id),
    CONSTRAINT uq_projects_id_workspace UNIQUE (id, workspace_id),
    CONSTRAINT fk_projects_workspace FOREIGN KEY (workspace_id) REFERENCES workspaces (id),
    CONSTRAINT ck_projects_name_not_blank CHECK (name ~ '\S'),
    CONSTRAINT ck_projects_description_not_blank CHECK (description IS NULL OR description ~ '\S'),
    CONSTRAINT ck_projects_status CHECK (status IN ('ACTIVE', 'ARCHIVED'))
);

CREATE UNIQUE INDEX uq_projects_workspace_name ON projects (workspace_id, lower(name));
