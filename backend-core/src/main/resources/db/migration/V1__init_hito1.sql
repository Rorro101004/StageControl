-- ==============================================================================
-- StageControl Hito 1 — Esquema Base (11 tablas)
-- Propiedad de escritura:
--   Java (RW): users, games, characters, organizations, organization_memberships,
--              tournaments, tournament_participants, match_sets, match_games
--   Python (RW): player_elo_ratings, processed_stream_events
-- ==============================================================================

CREATE TABLE users (
    id            UUID         PRIMARY KEY,
    email         VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    gamer_tag     VARCHAR(50)  NOT NULL UNIQUE,
    platform_role VARCHAR(20)  NOT NULL DEFAULT 'USER'
        CHECK (platform_role IN ('SUPER_ADMIN', 'USER')),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE games (
    id        UUID         PRIMARY KEY,
    slug      VARCHAR(50)  NOT NULL UNIQUE,
    name      VARCHAR(100) NOT NULL,
    is_active BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE TABLE characters (
    id      UUID        PRIMARY KEY,
    game_id UUID        NOT NULL REFERENCES games(id),
    slug    VARCHAR(50) NOT NULL,
    name    VARCHAR(80) NOT NULL,
    UNIQUE (game_id, slug)
);

CREATE TABLE organizations (
    id            UUID         PRIMARY KEY,
    slug          VARCHAR(80)  NOT NULL UNIQUE,
    name          VARCHAR(120) NOT NULL,
    owner_user_id UUID         NOT NULL REFERENCES users(id),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE organization_memberships (
    id              UUID        PRIMARY KEY,
    organization_id UUID        NOT NULL REFERENCES organizations(id),
    user_id         UUID        NOT NULL REFERENCES users(id),
    role            VARCHAR(20) NOT NULL CHECK (role IN ('ORG_ADMIN', 'STAFF')),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (organization_id, user_id)
);

CREATE INDEX idx_org_memberships_user_org
    ON organization_memberships (user_id, organization_id);

CREATE TABLE tournaments (
    id              UUID         PRIMARY KEY,
    organization_id UUID         NOT NULL REFERENCES organizations(id),
    game_id         UUID         NOT NULL REFERENCES games(id),
    name            VARCHAR(150) NOT NULL,
    bracket_format  VARCHAR(30)  NOT NULL DEFAULT 'SINGLE_ELIMINATION'
        CHECK (bracket_format IN ('SINGLE_ELIMINATION', 'DOUBLE_ELIMINATION')),
    best_of         SMALLINT     NOT NULL DEFAULT 3 CHECK (best_of IN (1, 3, 5)),
    status          VARCHAR(20)  NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT', 'REGISTRATION', 'IN_PROGRESS', 'COMPLETED')),
    starts_at       TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    UNIQUE (id, organization_id)
);

CREATE INDEX idx_tournaments_org_status
    ON tournaments (organization_id, status);

CREATE TABLE tournament_participants (
    id              UUID        PRIMARY KEY,
    tournament_id   UUID        NOT NULL,
    organization_id UUID        NOT NULL,
    user_id         UUID        NOT NULL REFERENCES users(id),
    seed_number     INT,
    checked_in      BOOLEAN     NOT NULL DEFAULT FALSE,
    registered_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    FOREIGN KEY (tournament_id, organization_id)
        REFERENCES tournaments (id, organization_id) ON DELETE CASCADE,
    UNIQUE (tournament_id, user_id)
);

CREATE TABLE match_sets (
    id                 UUID        PRIMARY KEY,
    tournament_id      UUID        NOT NULL,
    organization_id    UUID        NOT NULL,
    bracket_side       VARCHAR(20) NOT NULL DEFAULT 'WINNERS'
        CHECK (bracket_side IN ('WINNERS', 'LOSERS', 'GRAND_FINALS')),
    round_number       INT         NOT NULL,
    match_number       INT         NOT NULL,
    player1_user_id    UUID        REFERENCES users(id),
    player2_user_id    UUID        REFERENCES users(id),
    player1_score      SMALLINT    NOT NULL DEFAULT 0,
    player2_score      SMALLINT    NOT NULL DEFAULT 0,
    winner_user_id     UUID        REFERENCES users(id),
    status             VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'READY', 'IN_PROGRESS', 'COMPLETED')),
    next_winner_set_id UUID        REFERENCES match_sets(id),
    next_winner_slot   SMALLINT    CHECK (next_winner_slot IN (1, 2)),
    next_loser_set_id  UUID        REFERENCES match_sets(id),
    next_loser_slot    SMALLINT    CHECK (next_loser_slot IN (1, 2)),
    completed_at       TIMESTAMPTZ,
    FOREIGN KEY (tournament_id, organization_id)
        REFERENCES tournaments (id, organization_id) ON DELETE CASCADE
);

CREATE INDEX idx_match_sets_org_tournament
    ON match_sets (organization_id, tournament_id, bracket_side, round_number);

CREATE TABLE match_games (
    id              UUID     PRIMARY KEY,
    set_id          UUID     NOT NULL REFERENCES match_sets(id) ON DELETE CASCADE,
    organization_id UUID     NOT NULL,
    game_number     SMALLINT NOT NULL,
    p1_character_id UUID     NOT NULL REFERENCES characters(id),
    p2_character_id UUID     NOT NULL REFERENCES characters(id),
    winner_user_id  UUID     NOT NULL REFERENCES users(id),
    UNIQUE (set_id, game_number)
);

CREATE TABLE player_elo_ratings (
    user_id        UUID        NOT NULL REFERENCES users(id),
    game_id        UUID        NOT NULL REFERENCES games(id),
    elo_rating     INT         NOT NULL DEFAULT 1200,
    matches_played INT         NOT NULL DEFAULT 0,
    wins           INT         NOT NULL DEFAULT 0,
    losses         INT         NOT NULL DEFAULT 0,
    peak_elo       INT         NOT NULL DEFAULT 1200,
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, game_id)
);

CREATE INDEX idx_elo_game_rating
    ON player_elo_ratings (game_id, elo_rating DESC);

CREATE TABLE processed_stream_events (
    event_id     UUID         PRIMARY KEY,
    stream_name  VARCHAR(100) NOT NULL,
    event_type   VARCHAR(50)  NOT NULL,
    processed_at TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
