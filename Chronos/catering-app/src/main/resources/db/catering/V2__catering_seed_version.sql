CREATE TABLE catering_seed_version (
    version varchar(64) PRIMARY KEY,
    installed_at timestamptz NOT NULL DEFAULT now()
);
