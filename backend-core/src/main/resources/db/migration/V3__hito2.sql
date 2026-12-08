-- ==============================================================================
-- StageControl - Hito 2: Double Elimination, Player Profiles, Matchups & Upsets
-- ==============================================================================

ALTER TABLE tournaments
    ADD COLUMN stream_embed_url VARCHAR(500);

-- Global competitive profiles & character affinities (Java RW)
CREATE TABLE player_profiles (
    user_id           UUID         PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    country_code      VARCHAR(2),
    team_tag          VARCHAR(30),
    bio               VARCHAR(500),
    avatar_object_key VARCHAR(255),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE player_characters (
    user_id      UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    game_id      UUID        NOT NULL REFERENCES games(id) ON DELETE CASCADE,
    character_id UUID        NOT NULL REFERENCES characters(id) ON DELETE CASCADE,
    affinity     VARCHAR(20) NOT NULL CHECK (affinity IN ('MAIN', 'POCKET')),
    PRIMARY KEY (user_id, game_id, character_id)
);

CREATE INDEX idx_player_characters_game_char
    ON player_characters (game_id, character_id);

-- Competitive analytics (Python RW)
CREATE TABLE elo_history (
    id              UUID        PRIMARY KEY,
    user_id         UUID        NOT NULL REFERENCES users(id),
    game_id         UUID        NOT NULL REFERENCES games(id),
    set_id          UUID        NOT NULL REFERENCES match_sets(id) ON DELETE CASCADE,
    organization_id UUID        NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    elo_before      INT         NOT NULL,
    elo_after       INT         NOT NULL,
    delta           INT         NOT NULL,
    recorded_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, set_id)
);

CREATE INDEX idx_elo_history_user_game
    ON elo_history (user_id, game_id, recorded_at DESC);

CREATE TABLE character_matchups (
    game_id               UUID        NOT NULL REFERENCES games(id),
    character_id          UUID        NOT NULL REFERENCES characters(id),
    opponent_character_id UUID        NOT NULL REFERENCES characters(id),
    total_games           INT         NOT NULL DEFAULT 0,
    wins                  INT         NOT NULL DEFAULT 0,
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (game_id, character_id, opponent_character_id)
);

CREATE TABLE upset_alerts (
    id              UUID        PRIMARY KEY,
    organization_id UUID        NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    tournament_id   UUID        NOT NULL,
    set_id          UUID        NOT NULL UNIQUE REFERENCES match_sets(id) ON DELETE CASCADE,
    winner_user_id  UUID        NOT NULL REFERENCES users(id),
    loser_user_id   UUID        NOT NULL REFERENCES users(id),
    elo_gap         INT         NOT NULL DEFAULT 0,
    seed_gap        INT         NOT NULL DEFAULT 0,
    detected_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    FOREIGN KEY (tournament_id, organization_id)
        REFERENCES tournaments (id, organization_id) ON DELETE CASCADE
);

CREATE INDEX idx_upset_alerts_org_tournament
    ON upset_alerts (organization_id, tournament_id, detected_at DESC);
