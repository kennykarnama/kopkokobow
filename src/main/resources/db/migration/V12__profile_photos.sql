CREATE TABLE profile_photos (
    owner_type   TEXT NOT NULL CHECK (owner_type IN ('MEMBER', 'USER')),
    owner_id     BIGINT NOT NULL,
    content_type TEXT NOT NULL,
    content      BYTEA NOT NULL,
    updated_at   TEXT NOT NULL,
    updated_by   TEXT NOT NULL,
    PRIMARY KEY (owner_type, owner_id)
);
