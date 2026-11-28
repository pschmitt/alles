-- Everything a user can configure about their app (Home tiles, settings and
-- future sections), as one versioned JSON document. The user and admins edit
-- it; devices receive it in the snapshot. Seeded from the TOML on first use.
CREATE TABLE profiles (
    username TEXT PRIMARY KEY NOT NULL,
    document TEXT NOT NULL,
    version INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    updated_by TEXT NOT NULL
);
