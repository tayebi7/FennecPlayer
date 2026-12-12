import { createClient } from "npm:@supabase/supabase-js@2";

export const SESSION_TTL_MS = 5 * 60 * 1000;

export const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "content-type, authorization, apikey, x-client-info",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

export function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...cors, "Content-Type": "application/json" },
  });
}

export function db() {
  return createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
    { auth: { persistSession: false } },
  );
}

export async function sha256(v: string): Promise<string> {
  const d = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(v));
  return [...new Uint8Array(d)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

function b64(bytes: Uint8Array): string {
  let s = "";
  for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s);
}
function unb64(s: string): Uint8Array {
  return Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
}

async function key(): Promise<CryptoKey> {
  const raw = unb64(Deno.env.get("PLAYLIST_ENCRYPTION_KEY") ?? "");
  if (raw.length !== 32) throw new Error("PLAYLIST_ENCRYPTION_KEY must be base64 of 32 bytes");
  return crypto.subtle.importKey("raw", raw, "AES-GCM", false, ["encrypt", "decrypt"]);
}

export async function encrypt(value: unknown): Promise<string> {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const data = new TextEncoder().encode(JSON.stringify(value));
  const ct = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv }, await key(), data));
  return `${b64(iv)}.${b64(ct)}`;
}

export async function decrypt(value: string): Promise<any> {
  const [iv, ct] = value.split(".");
  const pt = await crypto.subtle.decrypt({ name: "AES-GCM", iv: unb64(iv) }, await key(), unb64(ct));
  return JSON.parse(new TextDecoder().decode(pt));
}

export function clean(v: unknown, max = 500): string {
  return typeof v === "string" ? v.trim().slice(0, max) : "";
}

function validUrl(raw: string): boolean {
  try {
    const u = new URL(raw);
    return u.protocol === "http:" || u.protocol === "https:";
  } catch {
    return false;
  }
}

export function validatePlaylist(input: any) {
  if (!input || typeof input !== "object") throw new Error("بيانات القائمة غير صالحة");
  const name = clean(input.name, 80) || "Fennec IPTV";
  const type = input.type === "M3U" ? "M3U" : input.type === "XTREAM" ? "XTREAM" : "";
  if (!type) throw new Error("نوع القائمة غير صالح");
  if (type === "XTREAM") {
    const server = clean(input.server, 1000);
    const username = clean(input.username, 200);
    const password = clean(input.password, 200);
    if (!validUrl(server) || !username || !password) {
      throw new Error("أدخل رابط السيرفر واسم المستخدم وكلمة المرور بشكل صحيح");
    }
    return { name, type, server: server.replace(/\/$/, ""), username, password, m3uUrl: "" };
  }
  const m3uUrl = clean(input.m3uUrl, 4000);
  if (!validUrl(m3uUrl)) throw new Error("رابط M3U يجب أن يبدأ بـ http:// أو https://");
  return { name, type, server: "", username: "", password: "", m3uUrl };
}

export async function readBody(req: Request): Promise<any> {
  try {
    const text = await req.text();
    if (text.length > 32_000) return null;
    return JSON.parse(text || "{}");
  } catch {
    return null;
  }
}
