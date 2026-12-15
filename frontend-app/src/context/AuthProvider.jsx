import { useEffect, useRef, useState } from "react";
import AuthContext from "./auth-context";
import { getCurrentUser } from "../services/authService";
import { wakeUpBackend } from "../api/axios";

const TOKEN_STORAGE_KEY = "token";
const USER_STORAGE_KEY = "fiep-user";

function isJwtExpired(token) {
    if (!token || typeof token !== "string") {
        return true;
    }
    const parts = token.split(".");
    if (parts.length !== 3) {
        return false;
    }
    try {
        const normalized = parts[1].replace(/-/g, "+").replace(/_/g, "/");
        const padded = normalized.padEnd(Math.ceil(normalized.length / 4) * 4, "=");
        const payload = JSON.parse(atob(padded));
        return typeof payload.exp === "number" && payload.exp * 1000 <= Date.now();
    } catch {
        return false;
    }
}

function readValidInitialToken() {
    const raw = localStorage.getItem(TOKEN_STORAGE_KEY);
    if (!raw) {
        return null;
    }
    if (isJwtExpired(raw)) {
        localStorage.removeItem(TOKEN_STORAGE_KEY);
        localStorage.removeItem(USER_STORAGE_KEY);
        return null;
    }
    return raw;
}

function readStoredUser(hasToken) {
    if (!hasToken) {
        return null;
    }
    try {
        const raw = localStorage.getItem(USER_STORAGE_KEY);
        if (!raw) {
            return null;
        }
        const parsed = JSON.parse(raw);
        return parsed && typeof parsed === "object" && parsed.role ? parsed : null;
    } catch {
        localStorage.removeItem(USER_STORAGE_KEY);
        return null;
    }
}

function persistStoredUser(profile) {
    if (profile) {
        localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(profile));
    } else {
        localStorage.removeItem(USER_STORAGE_KEY);
    }
}

export function AuthProvider({ children }) {
    const initialToken = readValidInitialToken();
    const initialUser = readStoredUser(Boolean(initialToken));

    const [token, setToken] = useState(initialToken);
    const [user, setUser] = useState(initialUser);
    const [loading, setLoading] = useState(Boolean(initialToken && !initialUser));
    const [error, setError] = useState("");
    const [refreshKey, setRefreshKey] = useState(0);
    const preloadedTokenRef = useRef(null);
    const userRef = useRef(initialUser);

    useEffect(() => {
        userRef.current = user;
    }, [user]);

    useEffect(() => {
        if (!token) {
            return undefined;
        }

        if (preloadedTokenRef.current === token) {
            preloadedTokenRef.current = null;
            return undefined;
        }

        const controller = new AbortController();
        wakeUpBackend();

        const verifySession = async () => {
            try {
                const profile = await getCurrentUser(controller.signal);
                setUser(profile);
                persistStoredUser(profile);
                setError("");
            } catch (requestError) {
                if (requestError.code === "ERR_CANCELED") {
                    return;
                }

                if (requestError.response?.status === 401) {
                    localStorage.removeItem(TOKEN_STORAGE_KEY);
                    localStorage.removeItem(USER_STORAGE_KEY);
                    setToken(null);
                    setUser(null);
                    setError("Your session has expired. Please sign in again.");
                    return;
                }

                // If we already have a cached profile, keep the workspace open while the backend wakes up.
                if (userRef.current) {
                    return;
                }

                // Retry once after waking up the backend container in case the first cold-start connection dropped.
                try {
                    await wakeUpBackend();
                    if (controller.signal.aborted) {
                        return;
                    }
                    const retryProfile = await getCurrentUser(controller.signal);
                    setUser(retryProfile);
                    persistStoredUser(retryProfile);
                    setError("");
                } catch (retryError) {
                    if (retryError.code === "ERR_CANCELED") {
                        return;
                    }
                    if (retryError.response?.status === 401) {
                        localStorage.removeItem(TOKEN_STORAGE_KEY);
                        localStorage.removeItem(USER_STORAGE_KEY);
                        setToken(null);
                        setUser(null);
                        setError("Your session has expired. Please sign in again.");
                        return;
                    }
                    setUser(null);
                    setError("Unable to load your account. Please retry.");
                }
            } finally {
                if (!controller.signal.aborted) {
                    setLoading(false);
                }
            }
        };

        verifySession();

        return () => controller.abort();
    }, [token, refreshKey]);

    const login = (newToken, profile = null) => {
        localStorage.setItem(TOKEN_STORAGE_KEY, newToken);
        persistStoredUser(profile);
        setError("");
        if (profile) {
            preloadedTokenRef.current = newToken;
            setUser(profile);
            setLoading(false);
        } else {
            preloadedTokenRef.current = null;
            setLoading(true);
        }
        setToken(newToken);
    };

    const logout = () => {
        preloadedTokenRef.current = null;
        localStorage.removeItem(TOKEN_STORAGE_KEY);
        localStorage.removeItem(USER_STORAGE_KEY);
        setToken(null);
        setUser(null);
        setError("");
        setLoading(false);
    };

    const retryUserLoad = () => {
        preloadedTokenRef.current = null;
        setLoading(true);
        setRefreshKey((current) => current + 1);
    };

    return (
        <AuthContext.Provider
            value={{
                user,
                loading,
                error,
                isAuthenticated: Boolean(token),
                login,
                logout,
                retryUserLoad
            }}
        >
            {children}
        </AuthContext.Provider>
    );
}
