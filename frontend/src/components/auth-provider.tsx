"use client";

import React, { createContext, useCallback, useContext, useEffect, useState } from "react";
import { api } from "@/lib/api";
import type { OrgRole, UserInfo } from "@/lib/types";

interface AuthContextValue {
  user: UserInfo | null;
  token: string | null;
  loading: boolean;
  login: (email: string, password: string) => Promise<UserInfo>;
  logout: () => void;
  getOrgRole: (orgId?: string) => OrgRole | null;
  isStaffOrAdmin: (orgId?: string) => boolean;
}

const AuthContext = createContext<AuthContextValue | null>(null);
const TOKEN_KEY = "sc_token";

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [token, setToken] = useState<string | null>(null);
  const [user, setUser] = useState<UserInfo | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    const saved = typeof window !== "undefined" ? window.localStorage.getItem(TOKEN_KEY) : null;
    if (!saved) {
      setLoading(false);
      return;
    }
    setToken(saved);
    api
      .me(saved)
      .then((me) => setUser(me))
      .catch(() => {
        window.localStorage.removeItem(TOKEN_KEY);
        setToken(null);
        setUser(null);
      })
      .finally(() => setLoading(false));
  }, []);

  const login = useCallback(async (email: string, password: string) => {
    const res = await api.login(email, password);
    window.localStorage.setItem(TOKEN_KEY, res.accessToken);
    setToken(res.accessToken);
    setUser(res.user);
    return res.user;
  }, []);

  const logout = useCallback(() => {
    window.localStorage.removeItem(TOKEN_KEY);
    setToken(null);
    setUser(null);
  }, []);

  const getOrgRole = useCallback(
    (orgId?: string): OrgRole | null => {
      if (!user) return null;
      if (orgId) {
        const match = user.memberships?.find((m) => m.organizationId === orgId);
        return match ? match.role : null;
      }
      if (user.memberships?.some((m) => m.role === "ORG_ADMIN")) return "ORG_ADMIN";
      if (user.memberships?.some((m) => m.role === "STAFF")) return "STAFF";
      return null;
    },
    [user]
  );

  const isStaffOrAdmin = useCallback(
    (orgId?: string): boolean => {
      if (!user) return false;
      if (user.platformRole === "SUPER_ADMIN") return true;
      const role = getOrgRole(orgId);
      return role === "ORG_ADMIN" || role === "STAFF";
    },
    [user, getOrgRole]
  );

  return (
    <AuthContext.Provider value={{ user, token, loading, login, logout, getOrgRole, isStaffOrAdmin }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error("useAuth must be used inside AuthProvider");
  }
  return ctx;
}
