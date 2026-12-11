CREATE TABLE workspaces (
    id         uuid         NOT NULL,
    name       varchar(120) NOT NULL,
    status     varchar(20)  NOT NULL,
    created_at timestamptz  NOT NULL,
    updated_at timestamptz  NOT NULL,
    CONSTRAINT pk_workspaces PRIMARY KEY (id),
    CONSTRAINT ck_workspaces_name_not_blank CHECK (name ~ '\S'),
    CONSTRAINT ck_workspaces_status CHECK (status IN ('ACTIVE', 'ARCHIVED'))
);
