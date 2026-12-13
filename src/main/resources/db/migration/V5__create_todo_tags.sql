ALTER TABLE todos ADD CONSTRAINT uq_todos_id_workspace UNIQUE (id, workspace_id);

CREATE TABLE todo_tags (
    id           uuid         NOT NULL,
    workspace_id uuid         NOT NULL,
    todo_id      uuid         NOT NULL,
    tag_id       uuid         NOT NULL,
    added_at     timestamptz  NOT NULL,
    CONSTRAINT pk_todo_tags PRIMARY KEY (id),
    CONSTRAINT uq_todo_tags_todo_tag UNIQUE (todo_id, tag_id),
    CONSTRAINT fk_todo_tags_todo_workspace FOREIGN KEY (todo_id, workspace_id) REFERENCES todos (id, workspace_id),
    CONSTRAINT fk_todo_tags_tag_workspace FOREIGN KEY (tag_id, workspace_id) REFERENCES tags (id, workspace_id)
);

CREATE INDEX ix_todo_tags_tag ON todo_tags (tag_id);
