CREATE TABLE project (
    id          UUID PRIMARY KEY,
    version     BIGINT                   NOT NULL,
    name        VARCHAR(120)             NOT NULL,
    description VARCHAR(2000)            NOT NULL,
    dataset_id  VARCHAR(100)             NOT NULL,
    plan        JSONB                    NOT NULL,
    layout      JSONB,
    settings    JSONB                    NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX project_updated_at_idx ON project (updated_at DESC);
