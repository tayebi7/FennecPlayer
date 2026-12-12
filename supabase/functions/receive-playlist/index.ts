import { clean, cors, db, decrypt, json, readBody, sha256 } from "../_shared/common.ts";

// يُستدعى من التلفزيون فقط بمرافقة deviceToken: status | approve | reject
Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);
  const body = await readBody(req);
  if (!body) return json({ error: "طلب غير صالح" }, 400);
  const token = clean(body.deviceToken, 100);
  if (token.length < 30) return json({ error: "Unauthorized" }, 401);
  const action = clean(body.action, 20);
  try {
    const supa = db();
    const tokenHash = await sha256(token);
    const nowIso = new Date().toISOString();

    const { data: rows, error } = await supa.from("remote_sessions")
      .select("id,status,request_id,expires_at")
      .eq("device_token_hash", tokenHash)
      .order("created_at", { ascending: false }).limit(1);
    if (error) throw error;
    const s = rows?.[0];
    if (!s) return json({ error: "جلسة الربط غير موجودة" }, 404);
    const expired = new Date(s.expires_at).getTime() <= Date.now();

    if (action === "status") {
      if (expired && (s.status === "waiting" || s.status === "pending")) {
        await supa.from("remote_sessions").update({ status: "expired" }).eq("id", s.id);
        await supa.from("remote_playlists").delete().eq("session_id", s.id);
        return json({ status: "expired" });
      }
      let summary = null;
      if (s.status === "pending") {
        const { data } = await supa.from("remote_playlists").select("encrypted_payload").eq("session_id", s.id).maybeSingle();
        if (data) {
          const p = await decrypt(data.encrypted_payload);
          summary = { name: p.name, type: p.type }; // بدون كلمة المرور
        }
      }
      return json({ status: s.status, requestId: s.request_id, playlist: summary });
    }

    const requestId = clean(body.requestId, 64);
    if (!requestId || s.request_id !== requestId || s.status !== "pending" || expired) {
      return json({ error: "طلب الربط غير موجود أو منتهي" }, 404);
    }

    if (action === "reject") {
      await supa.from("remote_sessions").update({ status: "rejected" }).eq("id", s.id).eq("status", "pending");
      await supa.from("remote_playlists").delete().eq("session_id", s.id);
      return json({ ok: true });
    }

    if (action === "approve") {
      const { data: upd, error: e1 } = await supa.from("remote_sessions")
        .update({ status: "consumed" }).eq("id", s.id).eq("status", "pending").gt("expires_at", nowIso).select("id");
      if (e1) throw e1;
      if (!upd?.length) return json({ error: "تم استخدام الطلب مسبقاً" }, 409);
      const { data } = await supa.from("remote_playlists").select("encrypted_payload").eq("session_id", s.id).maybeSingle();
      await supa.from("remote_playlists").delete().eq("session_id", s.id); // تسليم مرة واحدة ثم حذف
      if (!data) return json({ error: "لا توجد بيانات" }, 404);
      return json({ ok: true, playlist: await decrypt(data.encrypted_payload) });
    }
    return json({ error: "action غير معروف" }, 400);
  } catch (e) {
    console.error("receive-playlist:", (e as Error).message);
    return json({ error: "حدث خطأ داخلي" }, 500);
  }
});
