"use client";

import React, { useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { LogOut, Save, Upload } from "lucide-react";
import { api } from "@/lib/api";
import { useAuth } from "@/components/auth-provider";
import { displayGameName, initialsFor } from "@/lib/fgc";
import type { CharacterAffinity, Game, GameCharacter, PlayerProfile } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

export default function MePage() {
  const router = useRouter();
  const { user, token, loading: authLoading, logout } = useAuth();
  const [profile, setProfile] = useState<PlayerProfile | null>(null);
  const [games, setGames] = useState<Game[]>([]);
  const [selectedGameId, setSelectedGameId] = useState<string>("");
  const [gameChars, setGameChars] = useState<GameCharacter[]>([]);

  const [countryCode, setCountryCode] = useState("");
  const [teamTag, setTeamTag] = useState("");
  const [bio, setBio] = useState("");
  const [roster, setRoster] = useState<Record<string, CharacterAffinity>>({});

  const [statusMsg, setStatusMsg] = useState<string | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!authLoading && !user) {
      router.push("/login");
    }
  }, [authLoading, user, router]);

  useEffect(() => {
    if (!user) return;
    let active = true;
    Promise.all([api.getPlayer(user.id), api.listGames()])
      .then(([prof, gamesRes]) => {
        if (!active) return;
        setProfile(prof);
        setCountryCode(prof.countryCode ?? "");
        setTeamTag(prof.teamTag ?? "");
        setBio(prof.bio ?? "");
        setGames(gamesRes);
        if (gamesRes.length > 0) {
          setSelectedGameId(gamesRes[0].id);
        }
      })
      .catch((err) => {
        if (active) setErrorMsg(err instanceof Error ? err.message : "Error cargando perfil");
      });
    return () => {
      active = false;
    };
  }, [user]);

  useEffect(() => {
    if (!selectedGameId || !profile) return;
    let active = true;
    api.listCharacters(selectedGameId).then((chars) => {
      if (!active) return;
      setGameChars(chars);
      const next: Record<string, CharacterAffinity> = {};
      for (const pc of profile.characters) {
        if (pc.gameId === selectedGameId) {
          next[pc.characterId] = pc.affinity;
        }
      }
      setRoster(next);
    });
    return () => {
      active = false;
    };
  }, [selectedGameId, profile]);

  async function handleSaveProfile(e: React.FormEvent) {
    e.preventDefault();
    if (!token) return;
    setSaving(true);
    setErrorMsg(null);
    setStatusMsg(null);
    try {
      const updated = await api.updateMyProfile(token, {
        countryCode: countryCode || null,
        teamTag: teamTag || null,
        bio: bio || null,
      });
      setProfile(updated);
      setStatusMsg("Perfil actualizado correctamente.");
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : "No se pudo guardar el perfil");
    } finally {
      setSaving(false);
    }
  }

  async function handleAvatarUpload(e: React.ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0];
    if (!file || !token) return;
    setSaving(true);
    setErrorMsg(null);
    setStatusMsg(null);
    try {
      const updated = await api.uploadMyAvatar(token, file);
      setProfile(updated);
      setStatusMsg("Avatar subido a MinIO/S3 correctamente.");
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : "Error subiendo avatar");
    } finally {
      setSaving(false);
    }
  }

  function cycleAffinity(charId: string) {
    setRoster((prev) => {
      const current = prev[charId];
      const next = { ...prev };
      if (!current) next[charId] = "MAIN";
      else if (current === "MAIN") next[charId] = "POCKET";
      else delete next[charId];
      return next;
    });
  }

  async function handleSaveRoster() {
    if (!token || !selectedGameId) return;
    setSaving(true);
    setErrorMsg(null);
    setStatusMsg(null);
    try {
      const entries = Object.entries(roster).map(([characterId, affinity]) => ({
        characterId,
        affinity,
      }));
      const updated = await api.updateMyCharacters(token, selectedGameId, entries);
      setProfile(updated);
      setStatusMsg("Roster de personajes actualizado.");
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : "No se pudo guardar el roster");
    } finally {
      setSaving(false);
    }
  }

  if (authLoading || !user) {
    return (
      <div className="mx-auto max-w-4xl px-4 py-10 font-mono-tabular text-xs text-[#5C5A52]">
        Verificando sesión...
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-5xl px-4 py-6 space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4 border-2 border-[#141413] bg-white p-5 shadow-hard">
        <div className="flex items-center gap-4">
          {profile?.avatarUrl ? (
            <img
              src={profile.avatarUrl}
              alt={user.gamerTag}
              className="h-16 w-16 border-2 border-[#141413] object-cover"
            />
          ) : (
            <div className="flex h-16 w-16 items-center justify-center border-2 border-[#141413] bg-[#EAE7DF] font-display text-2xl font-extrabold">
              {initialsFor(user.gamerTag)}
            </div>
          )}
          <div>
            <h1 className="font-display text-3xl font-extrabold uppercase italic tracking-tight">
              {user.gamerTag}
            </h1>
            <div className="flex flex-wrap items-center gap-2 font-mono-tabular text-xs text-[#5C5A52]">
              <span>{user.email}</span>
              <Badge variant="hazard">{user.platformRole}</Badge>
              {user.memberships?.map((m) => (
                <Badge key={m.organizationId} variant="live">
                  {m.role}
                </Badge>
              ))}
            </div>
          </div>
        </div>

        <div className="flex items-center gap-2">
          <Link
            href={`/players/${user.id}`}
            className="border-2 border-[#141413] bg-[#FAF9F5] px-3 py-1.5 font-display text-xs font-bold uppercase hover:bg-white"
          >
            VER FICHA PÚBLICA →
          </Link>
          <Button
            variant="dark"
            size="sm"
            onClick={() => {
              logout();
              router.push("/login");
            }}
          >
            <LogOut className="h-3.5 w-3.5" />
            SALIR
          </Button>
        </div>
      </div>

      {statusMsg && (
        <div className="border-2 border-[#141413] bg-[#ECFDF5] px-4 py-2 font-mono-tabular text-xs font-bold text-[#065F46]">
          {statusMsg}
        </div>
      )}
      {errorMsg && (
        <div className="border-2 border-[#141413] bg-[#FEF2F2] px-4 py-2 font-mono-tabular text-xs font-bold text-[#991B1B]">
          {errorMsg}
        </div>
      )}

      <div className="grid grid-cols-1 gap-6 md:grid-cols-2">
        <form onSubmit={handleSaveProfile} className="border-2 border-[#141413] bg-white p-5 shadow-hard space-y-4">
          <h2 className="border-b-2 border-[#141413] pb-2 font-display text-xl font-extrabold uppercase">
            PERFIL COMPETITIVO &amp; AVATAR S3
          </h2>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block font-display text-xs font-bold uppercase">País (ISO 2)</label>
              <input
                type="text"
                maxLength={2}
                value={countryCode}
                onChange={(e) => setCountryCode(e.target.value.toUpperCase())}
                placeholder="ES"
                className="mt-1 w-full border-2 border-[#141413] bg-[#FAF9F5] px-3 py-1.5 font-mono-tabular text-sm uppercase"
              />
            </div>
            <div>
              <label className="block font-display text-xs font-bold uppercase">Team Tag</label>
              <input
                type="text"
                maxLength={30}
                value={teamTag}
                onChange={(e) => setTeamTag(e.target.value)}
                placeholder="SC"
                className="mt-1 w-full border-2 border-[#141413] bg-[#FAF9F5] px-3 py-1.5 font-mono-tabular text-sm"
              />
            </div>
          </div>

          <div>
            <label className="block font-display text-xs font-bold uppercase">Bio</label>
            <textarea
              rows={3}
              maxLength={500}
              value={bio}
              onChange={(e) => setBio(e.target.value)}
              className="mt-1 w-full border-2 border-[#141413] bg-[#FAF9F5] px-3 py-2 text-sm"
            />
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3 pt-1">
            <label className="btn-tactile inline-flex cursor-pointer items-center gap-2 border-2 border-[#141413] bg-[#FAF9F5] px-3 py-2 font-display text-xs font-bold uppercase hover:bg-white">
              <Upload className="h-3.5 w-3.5" />
              <span>SUBIR AVATAR (PNG/JPG/WEBP)</span>
              <input type="file" accept="image/png,image/jpeg,image/webp" onChange={handleAvatarUpload} className="hidden" />
            </label>

            <Button type="submit" variant="primary" disabled={saving}>
              <Save className="h-3.5 w-3.5" />
              GUARDAR PERFIL
            </Button>
          </div>
        </form>

        <section className="border-2 border-[#141413] bg-white p-5 shadow-hard space-y-4">
          <div className="flex items-center justify-between border-b-2 border-[#141413] pb-2">
            <h2 className="font-display text-xl font-extrabold uppercase">ROSTER MAIN / POCKET</h2>
            <div className="flex gap-1.5">
              {games.map((g) => (
                <button
                  key={g.id}
                  type="button"
                  onClick={() => setSelectedGameId(g.id)}
                  className={`border border-[#141413] px-2 py-0.5 font-mono-tabular text-[11px] font-bold uppercase cursor-pointer ${
                    selectedGameId === g.id ? "bg-[#141413] text-white" : "bg-[#F6F5F1]"
                  }`}
                >
                  {displayGameName(g).split(" ")[0]} {g.slug.toUpperCase()}
                </button>
              ))}
            </div>
          </div>

          <p className="font-mono-tabular text-xs text-[#5C5A52]">
            Haz clic en cada personaje para alternar: Sin asignar → MAIN → POCKET.
          </p>

          <div className="grid grid-cols-2 gap-2">
            {gameChars.map((c) => {
              const aff = roster[c.id];
              return (
                <button
                  key={c.id}
                  type="button"
                  onClick={() => cycleAffinity(c.id)}
                  className={`flex items-center justify-between border-2 border-[#141413] px-3 py-2 text-left cursor-pointer ${
                    aff === "MAIN"
                      ? "bg-[#D9381E] text-white"
                      : aff === "POCKET"
                      ? "bg-[#1D4ED8] text-white"
                      : "bg-[#FAF9F5] text-[#141413] hover:bg-white"
                  }`}
                >
                  <span className="font-display text-sm font-bold uppercase">{c.name}</span>
                  <span className="font-mono-tabular text-[10px] font-bold">
                    {aff ?? "—"}
                  </span>
                </button>
              );
            })}
          </div>

          <div className="flex justify-end pt-1">
            <Button type="button" variant="dark" disabled={saving} onClick={handleSaveRoster}>
              <Save className="h-3.5 w-3.5" />
              GUARDAR ROSTER
            </Button>
          </div>
        </section>
      </div>
    </div>
  );
}
