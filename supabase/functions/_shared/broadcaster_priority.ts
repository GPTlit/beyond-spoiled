export interface BroadcasterClassification {
  canonicalKey: string;
  isPriority: boolean;
  priorityTier: string | null;
  priorityRank: number;
  isArabic: boolean;
  isSports: boolean;
  isFootball: boolean;
  category: string;
  countryCode: string | null;
  countryName: string | null;
  countryRegion: string;
  languageCode: string | null;
  languageName: string | null;
  streamFormat: string;
  playbackStatus: string;
  verifiedCompetitions: string | null;
}

const PRIMARY_ARABIC_COUNTRIES: Record<string, string> = {
  TN: "Tunisia",
  MR: "Mauritania",
  MA: "Morocco",
  DZ: "Algeria",
  EG: "Egypt",
  SA: "Saudi Arabia",
  IQ: "Iraq",
  KW: "Kuwait",
  QA: "Qatar",
  AE: "UAE",
};

const SECONDARY_ARABIC_COUNTRIES: Record<string, string> = {
  JO: "Jordan",
  LB: "Lebanon",
  BH: "Bahrain",
  OM: "Oman",
  YE: "Yemen",
  SD: "Sudan",
  LY: "Libya",
  PS: "Palestine",
  SY: "Syria",
  SO: "Somalia",
  DJ: "Djibouti",
  KM: "Comoros",
};

const ALL_COUNTRY_NAMES: Record<string, string> = {
  ...PRIMARY_ARABIC_COUNTRIES,
  ...SECONDARY_ARABIC_COUNTRIES,
  US: "United States",
  GB: "United Kingdom",
  UK: "United Kingdom",
  FR: "France",
  ES: "Spain",
  DE: "Germany",
  IT: "Italy",
  PT: "Portugal",
  TR: "Turkey",
  BR: "Brazil",
  AR: "Argentina",
  CA: "Canada",
  AU: "Australia",
  NL: "Netherlands",
  JP: "Japan",
  KR: "South Korea",
  IN: "India",
  ZA: "South Africa",
  NG: "Nigeria",
  KE: "Kenya",
  INT: "International",
};

const ARABIC_CHAR_REGEX = /[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF]/;
const PRIVATE_IPV4_REGEX =
  /^(127\.|10\.|192\.168\.|169\.254\.|0\.|172\.(1[6-9]|2\d|3[0-1])\.)/;

export function isSafePublicHttpUrl(rawUrl: string): boolean {
  try {
    const parsed = new URL(rawUrl.trim());
    if (parsed.protocol !== "http:" && parsed.protocol !== "https:") return false;
    const host = parsed.hostname.toLowerCase();
    if (!host || host === "localhost" || host === "::1" || host.endsWith(".local") || host.endsWith(".internal")) {
      return false;
    }
    if (PRIVATE_IPV4_REGEX.test(host) || host.startsWith("fc") || host.startsWith("fd") || host.startsWith("fe80:")) {
      return false;
    }
    return true;
  } catch {
    return false;
  }
}

export function classifyStreamUrl(rawUrl: string): { format: string; status: string } {
  const clean = rawUrl.trim().toLowerCase();
  if (!isSafePublicHttpUrl(rawUrl)) {
    return { format: "UNSUPPORTED", status: "UNSUPPORTED" };
  }
  const pathOnly = clean.split("?")[0].split("#")[0];
  const unsupportedHosts = [
    "youtube.com/",
    "youtu.be/",
    "twitch.tv/",
    "dailymotion.com/",
    "vimeo.com/",
    "facebook.com/",
    "instagram.com/",
    "tiktok.com/",
  ];
  if (
    unsupportedHosts.some((h) => clean.includes(h)) ||
    pathOnly.endsWith(".html") ||
    pathOnly.endsWith(".htm") ||
    pathOnly.endsWith(".php")
  ) {
    return { format: "UNSUPPORTED", status: "UNSUPPORTED" };
  }
  if (pathOnly.endsWith(".m3u8") || clean.includes("/hls/") || clean.includes("format=m3u8")) {
    return { format: "HLS", status: "UNVERIFIED" };
  }
  if (pathOnly.endsWith(".mpd") || clean.includes("/dash/")) {
    return { format: "DASH", status: "UNVERIFIED" };
  }
  return { format: "TS", status: "UNVERIFIED" };
}

export function normalizeCanonicalKey(rawName: string, tvgId?: string | null): string {
  const combined = `${tvgId ?? ""} ${rawName}`
    .toLowerCase()
    .replace(/\b(hd|fhd|sd|4k|uhd|arabic|ar)\b/g, " ")
    .replace(/[أإآ]/g, "ا")
    .replace(/[^\p{L}\p{N} ]+/gu, " ")
    .replace(/\s+/g, " ")
    .trim();

  if (combined.includes("thmanyah") || combined.includes("ثمانية") || combined.includes("ثمانيه")) {
    const numMatch = combined.match(/\b([1-9])\b/);
    return numMatch ? `thmanyah_${numMatch[1]}` : "thmanyah_1";
  }
  if (combined.includes("supersport") || combined.includes("super sport")) {
    if (combined.includes("premier")) return "supersport_premier_league";
    if (combined.includes("laliga") || combined.includes("la liga")) return "supersport_laliga";
    if (combined.includes("football")) return "supersport_football";
    if (combined.includes("psl")) return "supersport_psl";
    if (combined.includes("variety")) return "supersport_variety";
    return "supersport_1";
  }
  if (combined.includes("espn") && combined.includes("africa")) {
    const numMatch = combined.match(/\b([1-4])\b/);
    return numMatch ? `espn_africa_${numMatch[1]}` : "espn_africa";
  }
  if (combined.includes("alwan") || combined.includes("الوان")) {
    const numMatch = combined.match(/\b([1-9])\b/);
    return numMatch ? `alwan_al_arabiya_${numMatch[1]}` : "alwan_al_arabiya";
  }
  if (combined.includes("bein") || combined.includes("بي ان") || combined.includes("بي إن")) {
    if (combined.includes("news") || combined.includes("اخبار")) return "bein_sports_news";
    const numMatch = combined.match(/\b([1-9])\b/);
    if (numMatch) return `bein_sports_${numMatch[1]}`;
    if (combined.includes("xtra 1") || combined.includes("extra 1")) return "bein_sports_xtra_1";
    if (combined.includes("xtra 2") || combined.includes("extra 2")) return "bein_sports_xtra_2";
    return "bein_sports_general";
  }
  if (combined.includes("ssc") || combined.includes("ksa sport") || combined.includes("riyadiya")) {
    const numMatch = combined.match(/\b([1-9])\b/);
    if (combined.includes("ssc")) return numMatch ? `ssc_${numMatch[1]}` : "ssc_1";
    return numMatch ? `ksa_sports_${numMatch[1]}` : "ksa_sports_1";
  }
  if (combined.includes("alkass") || combined.includes("al kass") || combined.includes("الكاس")) {
    const numMatch = combined.match(/\b([1-8])\b/);
    return numMatch ? `alkass_${numMatch[1]}` : "alkass_1";
  }
  if (combined.includes("abu dhabi sport") || combined.includes("ad sport") || combined.includes("ابوظبي")) {
    const numMatch = combined.match(/\b([1-4])\b/);
    return numMatch ? `ad_sports_${numMatch[1]}` : "ad_sports_1";
  }
  if (combined.includes("dubai sport") || combined.includes("دبي الرياض")) {
    const numMatch = combined.match(/\b([1-4])\b/);
    return numMatch ? `dubai_sports_${numMatch[1]}` : "dubai_sports_1";
  }
  return combined.replace(/\s+/g, "_").slice(0, 56) || "channel_unknown";
}

export function classifyChannel(input: {
  name: string;
  originalName?: string | null;
  rawCategory?: string | null;
  countryCode?: string | null;
  languageCode?: string | null;
  tvgId?: string | null;
  streamUrl: string;
}): BroadcasterClassification {
  const { name, originalName, rawCategory, tvgId, streamUrl } = input;
  const text = `${name} ${originalName ?? ""} ${tvgId ?? ""} ${rawCategory ?? ""}`.toLowerCase();
  const { format, status } = classifyStreamUrl(streamUrl);
  const canonicalKey = normalizeCanonicalKey(name, tvgId);

  let cc = input.countryCode?.trim().toUpperCase() || null;
  if (cc === "UK") cc = "GB";
  if (!cc && tvgId && tvgId.includes(".")) {
    const suffix = tvgId.split(".").pop()?.split("@")[0]?.trim().toUpperCase();
    if (suffix && suffix.length === 2 && /^[A-Z]{2}$/.test(suffix)) {
      cc = suffix === "UK" ? "GB" : suffix;
    }
  }
  if (!cc) {
    if (text.includes("saudi") || text.includes("thmanyah") || text.includes("ثمانية") || text.includes("ssc")) cc = "SA";
    else if (text.includes("bein") || text.includes("alkass") || text.includes("jazeera")) cc = "QA";
    else if (text.includes("abu dhabi") || text.includes("dubai") || text.includes("mbc")) cc = "AE";
    else if (text.includes("supersport") || text.includes("espn africa")) cc = "ZA";
    else if (text.includes("bbc")) cc = "GB";
    else if (text.includes("nbc") || text.includes("cnn") || text.includes("cnbc")) cc = "US";
  }

  const isArabic =
    ARABIC_CHAR_REGEX.test(name) ||
    ARABIC_CHAR_REGEX.test(originalName ?? "") ||
    (input.languageCode?.toLowerCase().startsWith("ar") ?? false) ||
    (cc !== null && (cc in PRIMARY_ARABIC_COUNTRIES || cc in SECONDARY_ARABIC_COUNTRIES)) ||
    text.includes("arabic") ||
    text.includes("mbc") ||
    text.includes("thmanyah") ||
    text.includes("al jazeera") ||
    text.includes("alwan") ||
    text.includes("alkass");

  const isFootball =
    text.includes("bein") ||
    text.includes("بي ان") ||
    text.includes("بي إن") ||
    text.includes("thmanyah") ||
    text.includes("ثمانية") ||
    text.includes("ثمانيه") ||
    text.includes("supersport") ||
    text.includes("espn africa") ||
    text.includes("ssc") ||
    text.includes("alkass") ||
    text.includes("al kass") ||
    text.includes("abu dhabi sport") ||
    text.includes("ad sport") ||
    text.includes("dubai sport") ||
    text.includes("ksa sport") ||
    text.includes("on time sport") ||
    text.includes("ontime sport") ||
    text.includes("arryadia") ||
    text.includes("football") ||
    text.includes("soccer") ||
    text.includes("premier league") ||
    text.includes("la liga");

  const isSports = isFootball || text.includes("sport") || text.includes("الرياضية");

  // Tier & Priority ranking aligned with Beyond requirements
  let priorityTier: string | null = null;
  let priorityRank = 1000;
  let verifiedCompetitions: string | null = null;

  if (text.includes("bein") || text.includes("بي ان") || text.includes("بي إن")) {
    priorityTier = "FOOTBALL_BEIN";
    priorityRank = text.includes("news") ? 5 : 10;
    verifiedCompetitions = "Premier League · La Liga · UEFA Champions League";
  } else if (text.includes("thmanyah") || text.includes("ثمانية") || text.includes("ثمانيه")) {
    priorityTier = "FOOTBALL_THMANYAH";
    priorityRank = 15;
    verifiedCompetitions = "Saudi Pro League · Saudi Competitions";
  } else if (text.includes("ssc") || text.includes("ksa sport") || text.includes("السعودية الرياض")) {
    priorityTier = "FOOTBALL_SAUDI";
    priorityRank = 20;
    verifiedCompetitions = "Saudi Pro League · Saudi Competitions";
  } else if (text.includes("supersport") || text.includes("super sport")) {
    priorityTier = "FOOTBALL_AFRICA";
    priorityRank = 24;
    verifiedCompetitions = "CAF Champions League · AFCON · African Football";
  } else if (text.includes("espn") && (text.includes("africa") || cc === "ZA" || cc === "NG" || cc === "KE")) {
    priorityTier = "FOOTBALL_AFRICA";
    priorityRank = 26;
    verifiedCompetitions = "African Football · CAF · ESPN Africa";
  } else if (
    text.includes("alkass") ||
    text.includes("al kass") ||
    text.includes("abu dhabi sport") ||
    text.includes("ad sport") ||
    text.includes("dubai sport") ||
    text.includes("on time sport") ||
    text.includes("arryadia") ||
    text.includes("kuwait sport") ||
    text.includes("sharjah sport") ||
    text.includes("iraqiya sport")
  ) {
    priorityTier = "FOOTBALL_ARABIC";
    priorityRank = 30;
  } else if (text.includes("alwan") || text.includes("ألوان") || text.includes("الوان")) {
    priorityTier = "ALWAN_AL_ARABIYA";
    priorityRank = 35;
  } else if (/\bmbc\b|mbc\s*[1-4]|mbc\s*(action|max|drama|masr|iraq|bollywood)|إم بي سي|ام بي سي/.test(text)) {
    priorityTier = "MBC_GROUP";
    if (/mbc\s*1\b/.test(text)) priorityRank = 40;
    else if (/mbc\s*2\b/.test(text)) priorityRank = 41;
    else if (/mbc\s*3\b/.test(text)) priorityRank = 42;
    else if (/mbc\s*action/.test(text)) priorityRank = 43;
    else if (/mbc\s*max/.test(text)) priorityRank = 44;
    else if (/mbc\s*drama/.test(text)) priorityRank = 45;
    else priorityRank = 48;
  } else if (/\bnbc\b|nbc\s*(news|sports)/.test(text)) {
    priorityTier = "NBC_NETWORK";
    priorityRank = 52;
  } else if (text.includes("al jazeera") || text.includes("aljazeera") || text.includes("الجزيرة")) {
    priorityTier = "NEWS_INTL";
    priorityRank = 54;
  } else if (/\bbbc\b/.test(text)) {
    priorityTier = "NEWS_INTL";
    priorityRank = 56;
  } else if (/\bcnn\b/.test(text)) {
    priorityTier = "NEWS_INTL";
    priorityRank = 58;
  } else if (/\bcnbc\b/.test(text)) {
    priorityTier = "NEWS_INTL";
    priorityRank = 60;
  } else if (/\bcbc\b/.test(text)) {
    priorityTier = "MBC_CBC_ARABIC";
    priorityRank = 62;
  } else if (text.includes("national geographic") || text.includes("nat geo") || text.includes("ناشيونال جيوغرافيك")) {
    priorityTier = "DOCUMENTARY_PRIORITY";
    priorityRank = 64;
  } else if (isFootball && isArabic) {
    priorityTier = "FOOTBALL_ARABIC";
    priorityRank = 70;
  } else if (isFootball) {
    priorityRank = 180;
  } else if (isSports) {
    priorityRank = 220;
  }

  const isPriority = priorityTier !== null;

  const category = (() => {
    if (isFootball) return "Football";
    if (isSports) return "Sports";
    if (/mbc\s*3|spacetoon|cartoon|kids|children|disney|nickelodeon/.test(text)) return "Kids";
    if (/mbc\s*2|mbc\s*max|mbc\s*action|mbc\s*drama|rotana|movie|cinema|film|aflam/.test(text)) return "Movies";
    if (/national geographic|nat geo|discovery|history|documentary|science/.test(text)) return "Documentary";
    if (/jazeera|arabiya|bbc|cnn|cnbc|nbc news|france 24|sky news|news|أخبار/.test(text)) return "News";
    if (/mbc\s*1|mbc|cbc|nbc|dmc|entertainment/.test(text)) return "Entertainment";
    const cleaned = (rawCategory ?? "").trim();
    return cleaned && cleaned.toLowerCase() !== "undefined"
      ? cleaned.charAt(0).toUpperCase() + cleaned.slice(1)
      : "Entertainment";
  })();

  const countryName = cc ? (ALL_COUNTRY_NAMES[cc] ?? cc) : null;
  const countryRegion = (() => {
    if (cc && cc in PRIMARY_ARABIC_COUNTRIES) return PRIMARY_ARABIC_COUNTRIES[cc];
    if (cc && cc in SECONDARY_ARABIC_COUNTRIES) return "Other Arabic Countries";
    return isArabic ? "Other Arabic Countries" : "International TV";
  })();

  const langCode = input.languageCode?.trim().toLowerCase() || (isArabic ? "ara" : "eng");
  const languageName = langCode === "ara" || langCode === "ar"
    ? "Arabic"
    : langCode === "fra" || langCode === "fr"
    ? "French"
    : langCode === "spa" || langCode === "es"
    ? "Spanish"
    : "English";

  return {
    canonicalKey,
    isPriority,
    priorityTier,
    priorityRank,
    isArabic,
    isSports,
    isFootball,
    category,
    countryCode: cc,
    countryName,
    countryRegion,
    languageCode: langCode,
    languageName,
    streamFormat: format,
    playbackStatus: status,
    verifiedCompetitions,
  };
}

export async function stableChannelId(streamUrl: string): Promise<string> {
  const data = new TextEncoder().encode(streamUrl.trim());
  const hashBuffer = await crypto.subtle.digest("SHA-256", data);
  const hashArray = Array.from(new Uint8Array(hashBuffer));
  const hex = hashArray.slice(0, 12).map((b) => b.toString(16).padStart(2, "0")).join("");
  return `sb_ch_${hex}`;
}

export interface ParsedM3uEntry {
  name: string;
  logoUrl: string | null;
  category: string;
  tvgId: string | null;
  countryCode: string | null;
  languageCode: string | null;
  userAgent: string | null;
  referer: string | null;
  streamUrl: string;
}

export function parseM3uText(content: string): ParsedM3uEntry[] {
  const lines = content.split(/\r?\n/);
  const entries: ParsedM3uEntry[] = [];
  let pendingName: string | null = null;
  let pendingLogo: string | null = null;
  let pendingGroup = "General";
  let pendingTvgId: string | null = null;
  let pendingCountry: string | null = null;
  let pendingLanguage: string | null = null;
  let pendingUa: string | null = null;
  let pendingRef: string | null = null;

  const attr = (line: string, key: string): string | null => {
    const m = line.match(new RegExp(`${key}="([^"]*)"`, "i"));
    return m && m[1].trim() ? m[1].trim() : null;
  };

  for (const rawLine of lines) {
    const line = rawLine.trim();
    if (!line) continue;
    if (line.startsWith("#EXTINF:")) {
      pendingLogo = attr(line, "tvg-logo");
      pendingGroup = attr(line, "group-title") || "General";
      pendingTvgId = attr(line, "tvg-id");
      pendingCountry = attr(line, "tvg-country");
      pendingLanguage = attr(line, "tvg-language");
      pendingUa = attr(line, "user-agent");
      pendingRef = attr(line, "referer");
      const commaIdx = line.lastIndexOf(",");
      pendingName = commaIdx >= 0 ? line.slice(commaIdx + 1).trim() : null;
    } else if (line.startsWith("#EXTVLCOPT:http-user-agent=")) {
      pendingUa = line.split("=").slice(1).join("=").trim() || pendingUa;
    } else if (line.startsWith("#EXTVLCOPT:http-referrer=")) {
      pendingRef = line.split("=").slice(1).join("=").trim() || pendingRef;
    } else if (!line.startsWith("#")) {
      const pipeIdx = line.indexOf("|");
      const urlPart = (pipeIdx >= 0 ? line.slice(0, pipeIdx) : line).trim();
      if (isSafePublicHttpUrl(urlPart)) {
        entries.push({
          name: pendingName || "Live Channel",
          logoUrl: pendingLogo,
          category: pendingGroup,
          tvgId: pendingTvgId,
          countryCode: pendingCountry,
          languageCode: pendingLanguage,
          userAgent: pendingUa,
          referer: pendingRef,
          streamUrl: urlPart,
        });
      }
      pendingName = null;
      pendingLogo = null;
      pendingGroup = "General";
      pendingTvgId = null;
      pendingCountry = null;
      pendingLanguage = null;
      pendingUa = null;
      pendingRef = null;
    }
  }
  return entries;
}
