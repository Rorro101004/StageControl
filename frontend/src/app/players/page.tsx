"use client";

import React, { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { Search } from "lucide-react";
import { api } from "@/lib/api";
import { displayGameName, initialsFor, shortGameTag } from "@/lib/fgc";
import type { Game, GameCharacter, LeaderboardEntry, PlayerProfile } from "@/lib/types";
import { Badge } from "@/components/ui/badge";

interface CharacterOption extends GameCharacter {
  gameSlug: string;
}

export default function PlayersDirectoryPage() {
  const [players, setPlayers] = useState<PlayerProfile[]>([]);
  const [games, setGames] = useState<Game[]>([]);
  const [allCharacters, setAllCharacters] = useState<CharacterOption[]>([]);
  const [eloByUser, setEloByUser] = useState<Record<string, LeaderboardEntry>>({});

  const [query, setQuery] = useState("");
  const [country, setCountry] = useState("");
  const [gameId, setGameId] = useState("");
  const [characterId, setCharacterId] = useState("");
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let active = true;
    api
      .listGames()
      .then(async (gamesRes) => {
        if (!active) return;
        setGames(gamesRes);

        const charLists = await Promise.all(
          gamesRes.map(async (g) => {
            const list = await api.listCharacters(g.id).catch(() => []);
            return list.map((c) => ({ ...c, gameSlug: g.slug }));
          })
        );
        if (!active) return;
        setAllCharacters(charLists.flat());

        const sf6 = gamesRes.find((g) => g.slug === "sf6") ?? gamesRes[0];
        if (sf6) {
          const lb = await api.getLeaderboard(sf6.id, 100).catch(() => []);
          if (!active) return;
          const map: Record<string, LeaderboardEntry> = {};
          for (const e of lb) map[e.user_id] = e;
          setEloByUser(map);
        }
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, []);

  const visibleCharacters = useMemo(
    () => (gameId ? allCharacters.filter((c) => c.gameId === gameId) : allCharacters),
    [allCharacters, gameId]
  );

  useEffect(() => {
    if (characterId && !visibleCharacters.some((c) => c.id === characterId)) {
      setCharacterId("");
    }
  }, [characterId, visibleCharacters]);

  useEffect(() => {
    let active = true;
    setLoading(true);
    api
      .listPlayers({
        q: query || undefined,
        country: country || undefined,
        gameId: gameId || undefined,
        characterId: characterId || undefined,
      })
      .then((res) => {
        if (active) setPlayers(res);
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [query, country, gameId, characterId]);

  const countries = useMemo(() => {
    const set = new Set<string>();
    for (const p of players) {
      if (p.countryCode) set.add(p.countryCode);
    }
    return Array.from(set).sort();
  }, [players]);

  return (
    <div className="mx-auto max-w-[1440px] px-4 py-6 space-y-6">
      <div className="border-2 border-[#141413] bg-white p-5 shadow-hard space-y-4">
        <div className="flex flex-wrap items-baseline justify-between gap-2 border-b-2 border-[#141413] pb-3">
          <h1 className="font-display text-3xl font-extrabold uppercase italic tracking-tight">
            DIRECTORIO DE JUGADORES
          </h1>
          <span className="font-mono-tabular text-xs font-bold text-[#5C5A52]">
            {players.length} PERFILES
          </span>
        </div>

        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <div className="relative">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-[#5C5A52]" />
            <input
              type="text"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Buscar tag o team..."
              className="w-full border-2 border-[#141413] bg-[#FAF9F5] py-2 pl-9 pr-3 font-mono-tabular text-xs focus:bg-white focus:outline-none"
            />
          </div>

          <select
            aria-label="Filtrar por país"
            value={country}
            onChange={(e) => setCountry(e.target.value)}
            className="border-2 border-[#141413] bg-[#FAF9F5] px-3 py-2 font-mono-tabular text-xs uppercase"
          >
            <option value="">Todos los países</option>
            {["ES", "JP", "US", "FR", "GB", "KR", "MX", "BR", "DE", "IT", ...countries]
              .filter((v, i, a) => a.indexOf(v) === i)
              .map((c) => (
                <option key={c} value={c}>
                  {c}
                </option>
              ))}
          </select>

          <select
            aria-label="Filtrar por juego"
            value={gameId}
            onChange={(e) => setGameId(e.target.value)}
            className="border-2 border-[#141413] bg-[#FAF9F5] px-3 py-2 font-mono-tabular text-xs"
          >
            <option value="">Todos los juegos</option>
            {games.map((g) => (
              <option key={g.id} value={g.id}>
                {displayGameName(g)}
              </option>
            ))}
          </select>

          <select
            aria-label="Filtrar por personaje"
            value={characterId}
            onChange={(e) => setCharacterId(e.target.value)}
            className="border-2 border-[#141413] bg-[#FAF9F5] px-3 py-2 font-mono-tabular text-xs"
          >
            <option value="">Todos los personajes</option>
            {visibleCharacters.map((c) => (
              <option key={c.id} value={c.id}>
                {gameId ? c.name : `${c.name} (${shortGameTag(c.gameSlug)})`}
              </option>
            ))}
          </select>
        </div>
      </div>

      {loading ? (
        <div className="py-12 text-center font-mono-tabular text-xs text-[#5C5A52]">
          Cargando jugadores...
        </div>
      ) : (
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {players.map((p) => {
            const elo = eloByUser[p.userId];
            const mainChar = p.characters.find((c) => c.affinity === "MAIN");
            const pocketChar = p.characters.find((c) => c.affinity === "POCKET");
            return (
              <Link
                key={p.userId}
                href={`/players/${p.userId}`}
                className="btn-tactile flex flex-col justify-between gap-3 border-2 border-[#141413] bg-white p-4 hover:bg-[#FAF9F5]"
              >
                <div className="flex items-start justify-between gap-3">
                  <div className="flex items-center gap-3">
                    {p.avatarUrl ? (
                      <img
                        src={p.avatarUrl}
                        alt={p.gamerTag}
                        className="h-12 w-12 border-2 border-[#141413] object-cover"
                      />
                    ) : (
                      <span className="inline-flex h-12 w-12 items-center justify-center border-2 border-[#141413] bg-[#EAE7DF] font-display text-lg font-extrabold">
                        {initialsFor(p.gamerTag)}
                      </span>
                    )}
                    <div>
                      <h2 className="font-display text-xl font-extrabold uppercase tracking-tight text-[#141413]">
                        {p.gamerTag}
                      </h2>
                      <div className="flex items-center gap-1.5 font-mono-tabular text-[11px] text-[#5C5A52]">
                        {p.teamTag && <span>[{p.teamTag}]</span>}
                        {p.countryCode && (
                          <span className="border border-[#DCD9D0] bg-[#F6F5F1] px-1">
                            {p.countryCode}
                          </span>
                        )}
                      </div>
                    </div>
                  </div>

                  {elo && (
                    <div className="border border-[#141413] bg-[#141413] px-2 py-1 text-right font-mono-tabular text-white">
                      <div className="text-[9px] text-[#B8B4A8]">ELO</div>
                      <div className="text-xs font-extrabold">{elo.elo_rating}</div>
                    </div>
                  )}
                </div>

                {p.bio && (
                  <p className="line-clamp-2 text-xs text-[#5C5A52]">{p.bio}</p>
                )}

                <div className="flex flex-wrap gap-1.5 pt-1">
                  {mainChar?.characterName && (
                    <Badge variant="live">MAIN: {mainChar.characterName}</Badge>
                  )}
                  {pocketChar?.characterName && (
                    <Badge variant="blue">POCKET: {pocketChar.characterName}</Badge>
                  )}
                </div>
              </Link>
            );
          })}
        </div>
      )}
    </div>
  );
}
