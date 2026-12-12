import { cors, db, json, SESSION_TTL_MS, sha256 } from "../_shared/common.ts";

// يُستدعى من التلفزيون: ينشئ جلسة مؤقتة ورمزاً عشوائياً من 8 أرقام.
Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);
  try {
    const supa = db();
    await supa.rpc("purge_remote_sessions");

    const deviceToken = crypto.getRandomValues(new Uint8Array(32));
    const token = btoa(String.fromCharCode(...deviceToken)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
    const expiresAt = new Date(Date.now() + SESSION_TTL_MS);

    for (let attempt = 0; attempt < 5; attempt++) {
      const n = crypto.getRandomValues(new Uint32Array(2));
      const code = String((n[0] * 4294967296 + n[1]) % 100_000_000).padStart(8, "0");
      const { error } = await supa.from("remote_sessions").insert({
        code_hash: await sha256(code),
        device_token_hash: await sha256(token),
        status: "waiting",
        expires_at: expiresAt.toISOString(),
      });
      if (error) {
        if (error.code === "23505") continue; // رمز مكرر: جرّب غيره
        throw error;
      }
      const web = (Deno.env.get("WEB_REMOTE_URL") ?? "").replace(/\/$/, "");
      return json({
        pairingCode: code,
        deviceToken: token,
        expiresAt: expiresAt.toISOString(),
        pairUrl: `${web}/?code=${code}`,
      }, 201);
    }
    return json({ error: "تعذر إنشاء رمز، حاول مجدداً" }, 503);
  } catch (e) {
    console.error("create-session:", (e as Error).message);
    return json({ error: "حدث خطأ داخلي" }, 500);
  }
});
