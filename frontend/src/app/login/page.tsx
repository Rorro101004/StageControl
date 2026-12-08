"use client";

import React, { useState } from "react";
import { useRouter } from "next/navigation";
import { KeyRound, ShieldAlert, ShieldCheck, User } from "lucide-react";
import { useAuth } from "@/components/auth-provider";
import { Button } from "@/components/ui/button";

const DEMO_ACCOUNTS = [
  {
    label: "ORG_ADMIN",
    email: "demo-p01@stagecontrol.gg",
    tag: "SC_Admin",
    desc: "Control total de la organización y torneos",
    icon: ShieldAlert,
    accent: "bg-[#D9381E] text-white",
  },
  {
    label: "STAFF",
    email: "demo-p02@stagecontrol.gg",
    tag: "IberiaStaff",
    desc: "Reporta sets en vivo y gestiona check-in",
    icon: ShieldCheck,
    accent: "bg-[#F59E0B] text-[#141413]",
  },
  {
    label: "PLAYER",
    email: "demo-p03@stagecontrol.gg",
    tag: "SolBad_ES",
    desc: "Edita tu perfil, avatar S3 y roster MAIN/POCKET",
    icon: User,
    accent: "bg-[#1D4ED8] text-white",
  },
] as const;

const DEMO_PASSWORD = "StageControlDemo123!";

export default function LoginPage() {
  const router = useRouter();
  const { login } = useAuth();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      await login(email, password);
      router.push("/me");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Credenciales inválidas");
    } finally {
      setSubmitting(false);
    }
  }

  async function handleQuickDemo(demoEmail: string) {
    setError(null);
    setEmail(demoEmail);
    setPassword(DEMO_PASSWORD);
    setSubmitting(true);
    try {
      await login(demoEmail, DEMO_PASSWORD);
      router.push("/me");
    } catch (err) {
      setError(err instanceof Error ? err.message : "No se pudo iniciar sesión demo");
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="mx-auto max-w-4xl px-4 py-8 space-y-6">
      <div className="border-2 border-[#141413] bg-white p-6 shadow-hard">
        <div className="mb-5 border-b-2 border-[#141413] pb-3">
          <h1 className="font-display text-3xl font-extrabold uppercase italic tracking-tight text-[#141413]">
            STAFF &amp; PLAYER PORTAL
          </h1>
          <p className="mt-1 font-mono-tabular text-xs text-[#5C5A52]">
            Autenticación JWT stateless contra backend-core (:8080)
          </p>
        </div>

        <div className="grid grid-cols-1 gap-6 md:grid-cols-2">
          <form onSubmit={handleSubmit} className="space-y-4">
            <div>
              <label htmlFor="login-email" className="block font-display text-sm font-bold uppercase">
                Email
              </label>
              <input
                id="login-email"
                type="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="demo-p02@stagecontrol.gg"
                className="mt-1 w-full border-2 border-[#141413] bg-[#FAF9F5] px-3 py-2 font-mono-tabular text-sm focus:bg-white focus:outline-none"
              />
            </div>

            <div>
              <label htmlFor="login-password" className="block font-display text-sm font-bold uppercase">
                Contraseña
              </label>
              <input
                id="login-password"
                type="password"
                required
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="••••••••••••"
                className="mt-1 w-full border-2 border-[#141413] bg-[#FAF9F5] px-3 py-2 font-mono-tabular text-sm focus:bg-white focus:outline-none"
              />
            </div>

            {error && (
              <div className="border-2 border-[#141413] bg-[#FEF2F2] px-3 py-2 font-mono-tabular text-xs text-[#991B1B]">
                {error}
              </div>
            )}

            <Button type="submit" variant="primary" size="lg" disabled={submitting} className="w-full">
              <KeyRound className="h-4 w-4" />
              {submitting ? "ACCEDIENDO..." : "INICIAR SESIÓN"}
            </Button>
          </form>

          <div className="space-y-3 border-t-2 border-[#141413] pt-4 md:border-l-2 md:border-t-0 md:pl-6 md:pt-0">
            <h2 className="font-display text-lg font-extrabold uppercase tracking-tight text-[#141413]">
              ACCESO RÁPIDO CUENTAS DEMO
            </h2>
            <p className="font-mono-tabular text-xs text-[#5C5A52]">
              Un clic inicia sesión con la contraseña precargada del seed.
            </p>

            <div className="space-y-2.5">
              {DEMO_ACCOUNTS.map((acc) => {
                const Icon = acc.icon;
                return (
                  <button
                    key={acc.label}
                    type="button"
                    disabled={submitting}
                    onClick={() => handleQuickDemo(acc.email)}
                    className="btn-tactile flex w-full items-center justify-between gap-3 border-2 border-[#141413] bg-[#FAF9F5] p-3 text-left hover:bg-white cursor-pointer"
                  >
                    <div>
                      <div className="flex items-center gap-2">
                        <span
                          className={`inline-flex items-center gap-1 border border-[#141413] px-1.5 py-0.5 font-mono-tabular text-[10px] font-bold ${acc.accent}`}
                        >
                          <Icon className="h-3 w-3" />
                          {acc.label}
                        </span>
                        <span className="font-display text-base font-extrabold uppercase">
                          {acc.tag}
                        </span>
                      </div>
                      <p className="mt-1 font-mono-tabular text-[11px] text-[#5C5A52]">{acc.desc}</p>
                    </div>
                    <span className="font-display text-xs font-extrabold uppercase text-[#D9381E]">
                      ENTRAR →
                    </span>
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
