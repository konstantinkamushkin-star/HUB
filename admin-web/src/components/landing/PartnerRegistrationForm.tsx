"use client";

import dynamic from "next/dynamic";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useMemo, useState } from "react";
import { apiRequest } from "@/lib/api";
import { probeSession } from "@/lib/auth";
import { formatPartnerRegistrationApiError } from "@/lib/partner-registration-errors";
import { getSiteOrigin } from "@/lib/site-origin";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { partnerCopy } from "@/lib/partner-copy";

const LocationMapPicker = dynamic(
  () =>
    import("./LocationMapPickerInner").then((m) => m.LocationMapPickerInner),
  {
    ssr: false,
    loading: () => <MapPickerLoading />,
  },
);

type Kind = "dive_center" | "shop";

type Props = {
  /** When false, hides the intro heading (e.g. on standalone /register-business). */
  showIntro?: boolean;
  /** Светлая тема для лендинга; тёмная — для встраивания на тёмный фон. */
  appearance?: "light" | "dark";
  /** Prefill from catalog "Я владелец" deep link. */
  claimShopId?: string;
  claimDiveCenterId?: string;
  initialKind?: Kind;
  initialName?: string;
  initialPhone?: string;
  initialEmail?: string;
  initialWebsite?: string;
  initialAddress?: string;
  initialCity?: string;
  initialCountry?: string;
  initialLat?: string;
  initialLng?: string;
};

type SessionResponse = {
  sessionToken: string;
  otpRequired?: boolean;
  otpSent?: boolean;
  /** Dev-only when SMTP is off. */
  otpCode?: string;
};

export function PartnerRegistrationForm({
  showIntro = true,
  appearance = "light",
  claimShopId,
  claimDiveCenterId,
  initialKind,
  initialName = "",
  initialPhone = "",
  initialEmail = "",
  initialWebsite = "",
  initialAddress = "",
  initialCity = "",
  initialCountry = "",
  initialLat = "",
  initialLng = "",
}: Props) {
  const router = useRouter();
  const { lang } = usePublicLocale();
  const t = partnerCopy(lang);
  const [kind, setKind] = useState<Kind>(
    initialKind ?? (claimShopId ? "shop" : "dive_center"),
  );
  const [shopType, setShopType] = useState<"offline" | "online">("offline");
  const [name, setName] = useState(initialName);
  const [description, setDescription] = useState("");
  const [contactEmail, setContactEmail] = useState(initialEmail);
  const [contactPhone, setContactPhone] = useState(initialPhone);
  const [country, setCountry] = useState(initialCountry);
  const [city, setCity] = useState(initialCity);
  const [address, setAddress] = useState(initialAddress);
  const [website, setWebsite] = useState(initialWebsite);
  const [latitude, setLatitude] = useState(initialLat);
  const [longitude, setLongitude] = useState(initialLng);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [legalAccepted, setLegalAccepted] = useState(false);
  /** Honeypot — leave empty; bots that autofill "company URL" are dropped server-side. */
  const [companyUrl, setCompanyUrl] = useState("");
  /** Email OTP step after session create (parity with mobile apps). */
  const [otpPhase, setOtpPhase] = useState(false);
  const [otpCode, setOtpCode] = useState("");
  const [pendingSessionToken, setPendingSessionToken] = useState<string | null>(
    null,
  );
  const [otpHint, setOtpHint] = useState<string | null>(null);
  /** Ownership claims require a private proof upload after email OTP (API-enforced). */
  const [proofFile, setProofFile] = useState<File | null>(null);
  const isClaim = Boolean(
    claimShopId?.trim() || claimDiveCenterId?.trim(),
  );

  const c = useMemo(() => {
    if (appearance === "light") {
      return {
        wrap: "text-slate-800",
        h2: "text-slate-900",
        intro: "text-slate-600",
        toggleBar: "border-slate-200 bg-sky-50/90",
        inactive: "text-slate-600 hover:text-slate-900",
        radio: "text-slate-700",
        label: "text-slate-600",
        field:
          "mt-1 w-full rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-900 shadow-sm outline-none focus:border-sky-500 focus:ring-2 focus:ring-sky-100",
        error: "text-red-600",
        success: "text-emerald-700",
      };
    }
    return {
      wrap: "text-zinc-100",
      h2: "text-white",
      intro: "text-zinc-400",
      toggleBar: "border-zinc-800 bg-zinc-900/40",
      inactive: "text-zinc-400 hover:text-zinc-200",
      radio: "text-zinc-300",
      label: "text-zinc-400",
      field:
        "mt-1 w-full rounded-md border border-zinc-700 bg-zinc-900 px-3 py-2 text-sm text-white outline-none focus:border-sky-600",
      error: "text-red-400",
      success: "text-emerald-400",
    };
  }, [appearance]);

  useEffect(() => {
    void probeSession().then((ok) => { if (ok) router.replace("/dashboard"); });
  }, [router]);

  const needCoords =
    kind === "dive_center" || (kind === "shop" && shopType === "offline");

  function buildConsentText(): string {
    const origin =
      getSiteOrigin() ||
      (typeof window !== "undefined" ? window.location.origin : "");
    const privacyUrl = origin ? `${origin}/privacy` : "/privacy";
    const agreementUrl = origin ? `${origin}/agreement` : "/agreement";
    return t.legalRecord(privacyUrl, agreementUrl, new Date().toISOString());
  }

  function buildSubmitBody(
    registrationSessionToken: string,
    proofDocumentUrl?: string | null,
  ) {
    const lat = latitude.trim()
      ? Number(latitude.replace(",", "."))
      : undefined;
    const lng = longitude.trim()
      ? Number(longitude.replace(",", "."))
      : undefined;

    const body: Record<string, unknown> = {
      kind,
      name: name.trim(),
      description: description.trim() || undefined,
      contactEmail: contactEmail.trim(),
      contactPhone: contactPhone.trim(),
      country: country.trim(),
      city: city.trim(),
      address: address.trim() || undefined,
      website: website.trim() || undefined,
      companyUrl: companyUrl.trim() || undefined,
      personalDataConsent: true,
      personalDataConsentText: buildConsentText(),
      registrationSessionToken,
    };

    if (kind === "shop") {
      body.shopType = shopType;
    }
    if (needCoords) {
      body.latitude = lat;
      body.longitude = lng;
    }
    if (claimShopId?.trim()) {
      body.claimShopId = claimShopId.trim();
    }
    if (claimDiveCenterId?.trim()) {
      body.claimDiveCenterId = claimDiveCenterId.trim();
    }
    if (proofDocumentUrl?.trim()) {
      body.proofDocumentUrl = proofDocumentUrl.trim();
    }
    return body;
  }

  function validateBeforeSession(): string | null {
    const lat = latitude.trim()
      ? Number(latitude.replace(",", "."))
      : undefined;
    const lng = longitude.trim()
      ? Number(longitude.replace(",", "."))
      : undefined;

    if (
      needCoords &&
      (lat === undefined ||
        lng === undefined ||
        Number.isNaN(lat) ||
        Number.isNaN(lng))
    ) {
      return t.errPickMap;
    }
    if (!legalAccepted) {
      return t.errLegal;
    }
    if (!contactEmail.trim().includes("@")) {
      return t.errEmail;
    }
    if (isClaim && !proofFile) {
      return t.errProof;
    }
    return null;
  }

  async function uploadClaimProof(
    sessionToken: string,
  ): Promise<string | null> {
    if (!isClaim) return null;
    if (!proofFile) {
      setError(
        t.errProof,
      );
      return null;
    }
    const fd = new FormData();
    fd.append("file", proofFile);
    const res = await apiRequest<{ url?: string; path?: string }>(
      "/v1/partner-registrations/proof",
      {
        method: "POST",
        headers: { "X-Registration-Session": sessionToken },
        body: fd,
      },
    );
    if (!res.ok) {
      setError(
        formatPartnerRegistrationApiError(
          res.errorMessage ??
            t.errUpload,
          res.status,
        ),
      );
      return null;
    }
    const proofUrl = (res.data?.url ?? res.data?.path ?? "").trim();
    if (!proofUrl) {
      setError(t.errNoUrl);
      return null;
    }
    return proofUrl;
  }

  async function submitWithToken(sessionToken: string) {
    const proofDocumentUrl = await uploadClaimProof(sessionToken);
    if (isClaim && !proofDocumentUrl) {
      return false;
    }
    const res = await apiRequest<{
      message?: string;
      verificationRequestId?: string;
    }>("/v1/partner-registrations", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(buildSubmitBody(sessionToken, proofDocumentUrl)),
    });
    if (!res.ok) {
      setError(
        formatPartnerRegistrationApiError(res.errorMessage, res.status),
      );
      return false;
    }
    setSuccess(
      res.data?.message ??
        t.success,
    );
    setOtpPhase(false);
    setPendingSessionToken(null);
    setOtpCode("");
    setOtpHint(null);
    setProofFile(null);
    return true;
  }

  async function onSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    setSuccess(null);

    const validationError = validateBeforeSession();
    if (validationError) {
      setError(validationError);
      return;
    }

    setLoading(true);
    try {
      const sessionRes = await apiRequest<SessionResponse>(
        "/v1/partner-registrations/session",
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ email: contactEmail.trim() }),
        },
      );
      if (!sessionRes.ok || !sessionRes.data?.sessionToken) {
        setError(
          formatPartnerRegistrationApiError(
            sessionRes.errorMessage ??
              t.errOtpStart,
            sessionRes.status,
          ),
        );
        return;
      }

      const session = sessionRes.data;
      if (session.otpRequired) {
        const devCode = session.otpCode?.trim();
        if (devCode) {
          const verifyRes = await apiRequest(
            "/v1/partner-registrations/session/verify-otp",
            {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({
                sessionToken: session.sessionToken,
                code: devCode,
              }),
            },
          );
          if (!verifyRes.ok) {
            setError(
              formatPartnerRegistrationApiError(
                verifyRes.errorMessage ??
                  t.errOtpVerify,
                verifyRes.status,
              ),
            );
            return;
          }
          await submitWithToken(session.sessionToken);
          return;
        }
        setPendingSessionToken(session.sessionToken);
        setOtpPhase(true);
        setOtpHint(
          session.otpSent
            ? t.otpSent
            : t.otpEnter,
        );
        setOtpCode("");
        return;
      }

      await submitWithToken(session.sessionToken);
    } finally {
      setLoading(false);
    }
  }

  async function onVerifyOtp(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    const token = pendingSessionToken?.trim();
    const code = otpCode.trim();
    if (!token) {
      setError(t.errSession);
      setOtpPhase(false);
      return;
    }
    if (!code) {
      setError(t.errCodeEmpty);
      return;
    }

    setLoading(true);
    try {
      const verifyRes = await apiRequest(
        "/v1/partner-registrations/session/verify-otp",
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ sessionToken: token, code }),
        },
      );
      if (!verifyRes.ok) {
        setError(
          formatPartnerRegistrationApiError(
            verifyRes.errorMessage ??
              t.errCodeBad,
            verifyRes.status,
          ),
        );
        return;
      }
      await submitWithToken(token);
    } finally {
      setLoading(false);
    }
  }

  function cancelOtp() {
    setOtpPhase(false);
    setPendingSessionToken(null);
    setOtpCode("");
    setOtpHint(null);
    setError(null);
    setLoading(false);
  }

  return (
    <div className={c.wrap}>
      {showIntro ? (
        <>
          <h2 className={`text-xl font-semibold sm:text-2xl ${c.h2}`}>
            {t.title}
          </h2>
          <p className={`mt-2 text-sm ${c.intro}`}>{t.intro}</p>
        </>
      ) : null}

      <div className={`mt-6 flex rounded-lg border p-1 ${c.toggleBar}`}>
        <button
          type="button"
          onClick={() => setKind("dive_center")}
          disabled={otpPhase || loading}
          className={`flex-1 rounded-md py-2 text-sm font-medium transition-colors ${
            kind === "dive_center"
              ? "bg-sky-500 text-white shadow-sm"
              : c.inactive
          }`}
        >
          {t.diveCenter}
        </button>
        <button
          type="button"
          onClick={() => setKind("shop")}
          disabled={otpPhase || loading}
          className={`flex-1 rounded-md py-2 text-sm font-medium transition-colors ${
            kind === "shop" ? "bg-sky-500 text-white shadow-sm" : c.inactive
          }`}
        >
          {t.shop}
        </button>
      </div>

      {kind === "shop" ? (
        <div className={`mt-4 flex flex-wrap gap-4 text-sm ${c.radio}`}>
          <label className="flex cursor-pointer items-center gap-2">
            <input
              type="radio"
              name="shopType"
              checked={shopType === "offline"}
              onChange={() => setShopType("offline")}
              disabled={otpPhase || loading}
            />
            {t.offline}
          </label>
          <label className="flex cursor-pointer items-center gap-2">
            <input
              type="radio"
              name="shopType"
              checked={shopType === "online"}
              onChange={() => setShopType("online")}
              disabled={otpPhase || loading}
            />
            {t.online}
          </label>
        </div>
      ) : null}

      {otpPhase ? (
        <form onSubmit={onVerifyOtp} className="mt-6 space-y-4">
          <p className={`text-sm ${c.intro}`}>
            {otpHint ?? t.otpFallback}
          </p>
          <div>
            <label className={`block text-xs font-medium ${c.label}`}>
              {t.otpCode}
            </label>
            <input
              value={otpCode}
              onChange={(e) => setOtpCode(e.target.value)}
              required
              inputMode="numeric"
              autoComplete="one-time-code"
              className={c.field}
              disabled={loading}
            />
          </div>
          {error ? (
            <p className={`text-sm ${c.error}`} role="alert">
              {error}
            </p>
          ) : null}
          {success ? (
            <p className={`text-sm ${c.success}`} role="status">
              {success}
            </p>
          ) : null}
          <div className="flex flex-col gap-2 sm:flex-row">
            <button
              type="submit"
              disabled={loading || !otpCode.trim()}
              className="flex-1 rounded-lg bg-gradient-to-r from-sky-500 to-cyan-500 py-2.5 text-sm font-semibold text-white shadow-md shadow-sky-500/25 transition hover:from-sky-400 hover:to-cyan-400 disabled:opacity-50"
            >
              {loading ? t.checking : t.confirmSend}
            </button>
            <button
              type="button"
              onClick={cancelOtp}
              disabled={loading}
              className={`flex-1 rounded-lg border py-2.5 text-sm font-medium disabled:opacity-50 ${
                appearance === "light"
                  ? "border-slate-200 bg-white text-slate-700"
                  : "border-zinc-700 bg-zinc-900 text-zinc-200"
              }`}
            >
              {t.back}
            </button>
          </div>
        </form>
      ) : (
        <form onSubmit={onSubmit} className="mt-6 space-y-4">
          {/* Honeypot: visually hidden from humans, present for autofill bots. */}
          <div
            aria-hidden="true"
            style={{
              position: "absolute",
              left: "-10000px",
              top: "auto",
              width: 1,
              height: 1,
              overflow: "hidden",
            }}
          >
            <label htmlFor="company_url_hp">Company URL</label>
            <input
              id="company_url_hp"
              name="companyUrl"
              type="text"
              tabIndex={-1}
              autoComplete="off"
              value={companyUrl}
              onChange={(e) => setCompanyUrl(e.target.value)}
            />
          </div>
          <div>
            <label className={`block text-xs font-medium ${c.label}`}>
              {t.name}
            </label>
            <input
              value={name}
              onChange={(e) => setName(e.target.value)}
              required
              minLength={2}
              className={c.field}
            />
          </div>
          <div>
            <label className={`block text-xs font-medium ${c.label}`}>
              {t.descriptionOptional}
            </label>
            <textarea
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              rows={3}
              className={c.field}
            />
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div>
              <label className={`block text-xs font-medium ${c.label}`}>
                {t.email}
              </label>
              <input
                type="email"
                value={contactEmail}
                onChange={(e) => setContactEmail(e.target.value)}
                required
                className={c.field}
              />
            </div>
            <div>
              <label className={`block text-xs font-medium ${c.label}`}>
                {t.phone}
              </label>
              <input
                type="tel"
                value={contactPhone}
                onChange={(e) => setContactPhone(e.target.value)}
                required
                minLength={5}
                className={c.field}
              />
            </div>
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div>
              <label className={`block text-xs font-medium ${c.label}`}>
                {t.country}
              </label>
              <input
                value={country}
                onChange={(e) => setCountry(e.target.value)}
                required
                minLength={2}
                className={c.field}
              />
            </div>
            <div>
              <label className={`block text-xs font-medium ${c.label}`}>
                {t.city}
              </label>
              <input
                value={city}
                onChange={(e) => setCity(e.target.value)}
                required
                minLength={2}
                className={c.field}
              />
            </div>
          </div>
          <div>
            <label className={`block text-xs font-medium ${c.label}`}>
              {t.street}
            </label>
            <input
              value={address}
              onChange={(e) => setAddress(e.target.value)}
              className={c.field}
            />
          </div>
          <div>
            <label className={`block text-xs font-medium ${c.label}`}>
              {t.websiteOptional}
            </label>
            <input
              type="url"
              value={website}
              onChange={(e) => setWebsite(e.target.value)}
              placeholder="https://"
              className={c.field}
            />
          </div>
          {needCoords ? (
            <LocationMapPicker
              lat={
                latitude.trim()
                  ? (() => {
                      const n = Number(latitude.replace(",", "."));
                      return Number.isNaN(n) ? null : n;
                    })()
                  : null
              }
              lng={
                longitude.trim()
                  ? (() => {
                      const n = Number(longitude.replace(",", "."));
                      return Number.isNaN(n) ? null : n;
                    })()
                  : null
              }
              onChange={(la, lo) => {
                setLatitude(la.toFixed(6));
                setLongitude(lo.toFixed(6));
              }}
              buildAddressLine={() =>
                [address, city, country]
                  .map((s) => s.trim())
                  .filter(Boolean)
                  .join(", ")
              }
              hasFullAddress={() => {
                const ctry = country.trim();
                const ct = city.trim();
                const ad = address.trim();
                return Boolean(ctry.length > 0 && ct.length > 0 && ad.length > 0);
              }}
              appearance={appearance}
            />
          ) : null}

          {isClaim ? (
            <div>
              <label className={`block text-xs font-medium ${c.label}`}>
                {t.proofTitle}
              </label>
              <p className={`mt-1 text-xs ${c.intro}`}>{t.proofHint}</p>
              <input
                type="file"
                accept="image/jpeg,image/png,image/webp,application/pdf,.jpg,.jpeg,.png,.webp,.pdf"
                className={`${c.field} mt-2 file:mr-3 file:rounded file:border-0 file:bg-sky-50 file:px-3 file:py-1.5 file:text-sm file:font-medium file:text-sky-700`}
                disabled={loading}
                onChange={(e) => {
                  const f = e.target.files?.[0] ?? null;
                  setProofFile(f);
                }}
              />
              {proofFile ? (
                <p className={`mt-1 text-xs ${c.intro}`}>
                  {t.proofSelected}: {proofFile.name}
                </p>
              ) : null}
            </div>
          ) : null}

          {error ? (
            <p className={`text-sm ${c.error}`} role="alert">
              {error}
            </p>
          ) : null}
          {success ? (
            <p className={`text-sm ${c.success}`} role="status">
              {success}
            </p>
          ) : null}

          <div
            className={`rounded-xl border p-4 text-sm ${
              appearance === "light"
                ? "border-slate-200 bg-slate-50/80"
                : "border-zinc-700 bg-zinc-900/50"
            }`}
          >
            <label className={`flex cursor-pointer gap-3 ${c.radio}`}>
              <input
                type="checkbox"
                checked={legalAccepted}
                onChange={(e) => setLegalAccepted(e.target.checked)}
                className="mt-0.5 h-4 w-4 shrink-0 rounded border-slate-300 text-sky-600 focus:ring-sky-500"
              />
              <span>
                {t.legalLead}{" "}
                <Link
                  href="/privacy"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="font-medium text-sky-600 underline hover:text-sky-700"
                >
                  {t.privacy}
                </Link>{" "}
                {t.legalAnd}{" "}
                <Link
                  href="/agreement"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="font-medium text-sky-600 underline hover:text-sky-700"
                >
                  {t.agreement}
                </Link>{" "}
                {t.legalTail}
              </span>
            </label>
          </div>

          <button
            type="submit"
            disabled={loading || !legalAccepted || (isClaim && !proofFile)}
            className="w-full rounded-lg bg-gradient-to-r from-sky-500 to-cyan-500 py-2.5 text-sm font-semibold text-white shadow-md shadow-sky-500/25 transition hover:from-sky-400 hover:to-cyan-400 disabled:opacity-50"
          >
            {loading ? t.sending : t.submit}
          </button>
        </form>
      )}
    </div>
  );
}

function MapPickerLoading() {
  const { lang } = usePublicLocale();
  return (
    <div className="flex h-[240px] items-center justify-center rounded-xl border border-slate-200 bg-slate-50 text-sm text-slate-500">
      {partnerCopy(lang).mapLoading}
    </div>
  );
}
