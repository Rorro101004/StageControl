"use client";

import React, { useEffect, useState } from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { Radio, ShieldCheck, User } from "lucide-react";
import { api } from "@/lib/api";
import { useAuth } from "@/components/auth-provider";
import { cn } from "@/lib/utils";
import type { Organization, Tournament } from "@/lib/types";

export function Navbar() {
  const pathname = usePathname();
  const { user, getOrgRole } = useAuth();
  const [org, setOrg] = useState<Organization | null>(null);
  const [liveTournament, setLiveTournament] = useState<Tournament | null>(null);

  useEffect(() => {
    let active = true;
    api
      .listOrganizations()
      .then(async (orgs) => {
        if (!active || orgs.length === 0) return;
        const picked = orgs.find((o) => o.slug === "stagecontrol-demo") ?? orgs[0];
        setOrg(picked);
        const tournaments = await api.listOrgTournaments(picked.id);
        if (!active) return;
        const live = tournaments.find((t) => t.status === "IN_PROGRESS") ?? null;
        setLiveTournament(live);
      })
      .catch(() => {
        // Navbar degrades silently when API is offline.
      });
    return () => {
      active = false;
    };
  }, []);

  const navItems = [
    { href: "/", label: "Torneos", active: pathname === "/" || pathname.startsWith("/tournaments") },
    { href: "/analytics", label: "Analítica", active: pathname.startsWith("/analytics") },
    { href: "/players", label: "Jugadores", active: pathname.startsWith("/players") },
    { href: user ? "/me" : "/login", label: "Staff Portal", active: pathname === "/me" || pathname === "/login" },
  ];

  const roleLabel = user ? getOrgRole(org?.id) ?? user.platformRole : null;

  return (
    <header className="sticky top-0 z-40 h-12 w-full border-b-2 border-[#141413] bg-[#141413] text-white">
      <div className="mx-auto flex h-full max-w-[1440px] items-center justify-between gap-3 px-4">
        <div className="flex items-center gap-3">
          <Link
            href="/"
            className="font-display text-xl font-extrabold uppercase italic tracking-tight text-white hover:text-[#F59E0B]"
          >
            STAGECONTROL
          </Link>
          <span className="hidden text-[#5C5A52] sm:inline">/</span>
          <span className="hidden border border-[#3F3E38] bg-[#23221F] px-2 py-0.5 font-mono-tabular text-[11px] font-bold uppercase tracking-wider text-[#F6F5F1] sm:inline-block">
            {org ? org.name : "STAGECONTROL IBERIA"}
          </span>
        </div>

        <nav aria-label="Principal" className="flex items-center gap-1 sm:gap-5">
          {navItems.map((item) => (
            <Link
              key={item.href}
              href={item.href}
              className={cn(
                "px-2 py-1 font-display text-sm font-bold uppercase tracking-wider transition-colors",
                item.active
                  ? "border-b-2 border-[#D9381E] text-white"
                  : "text-[#B8B4A8] hover:text-white"
              )}
            >
              {item.label}
            </Link>
          ))}
        </nav>

        <div className="flex items-center gap-2.5">
          {liveTournament && (
            <Link
              href={`/tournaments/${liveTournament.id}`}
              className="hidden items-center gap-1.5 border border-[#D9381E] bg-[#D9381E] px-2.5 py-1 font-mono-tabular text-[11px] font-bold uppercase tracking-wider text-white hover:bg-[#B82D16] md:inline-flex"
            >
              <Radio className="h-3 w-3 animate-pulse" />
              <span>LIVE: {liveTournament.name.split("—")[0].trim()}</span>
            </Link>
          )}

          {user ? (
            <Link
              href="/me"
              className="inline-flex items-center gap-1.5 border border-[#3F3E38] bg-[#23221F] px-2.5 py-1 font-mono-tabular text-[11px] font-bold uppercase tracking-wider text-white hover:border-[#F59E0B]"
            >
              <ShieldCheck className="h-3.5 w-3.5 text-[#F59E0B]" />
              <span className="hidden sm:inline">{user.gamerTag}</span>
              <span className="border-l border-[#3F3E38] pl-1.5 text-[#F59E0B]">{roleLabel}</span>
            </Link>
          ) : (
            <Link
              href="/login"
              className="inline-flex items-center gap-1.5 border border-[#3F3E38] bg-[#23221F] px-2.5 py-1 font-mono-tabular text-[11px] font-bold uppercase tracking-wider text-white hover:border-white"
            >
              <User className="h-3.5 w-3.5" />
              <span>ACCEDER</span>
            </Link>
          )}
        </div>
      </div>
    </header>
  );
}
