"use client";

import {
  createContext,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import {
  PUBLIC_COPY,
  isPublicLang,
  type PublicLang,
} from "@/lib/public-copy";

const STORAGE_KEY = "divehub_public_lang";

type PublicLocaleValue = {
  lang: PublicLang;
  setLang: (lang: PublicLang) => void;
  copy: (typeof PUBLIC_COPY)[PublicLang];
};

const PublicLocaleContext = createContext<PublicLocaleValue | null>(null);

export function PublicLocaleProvider({ children }: { children: ReactNode }) {
  const [lang, setLangState] = useState<PublicLang>("ru");

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const fromQuery = params.get("lang");
    const saved = localStorage.getItem(STORAGE_KEY);
    const browser = navigator.language.slice(0, 2).toLowerCase();
    const next = [fromQuery, saved, browser].find(isPublicLang);
    if (next) setLangState(next);
  }, []);

  useEffect(() => {
    document.documentElement.lang = lang;
    document.documentElement.dir = lang === "ar" ? "rtl" : "ltr";
  }, [lang]);

  const value = useMemo<PublicLocaleValue>(
    () => ({
      lang,
      setLang: (next) => {
        setLangState(next);
        localStorage.setItem(STORAGE_KEY, next);
      },
      copy: PUBLIC_COPY[lang],
    }),
    [lang],
  );

  return (
    <PublicLocaleContext.Provider value={value}>
      {children}
    </PublicLocaleContext.Provider>
  );
}

export function usePublicLocale(): PublicLocaleValue {
  const value = useContext(PublicLocaleContext);
  if (!value) {
    return {
      lang: "ru",
      setLang: () => {},
      copy: PUBLIC_COPY.ru,
    };
  }
  return value;
}
