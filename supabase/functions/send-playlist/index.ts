import { clean, cors, db, encrypt, json, readBody, sha256, validatePlaylist } from "../_shared/common.ts";

// يُستدعى من صفحة Fennec Remote: يشفّر القائمة ويربطها بالجلسة (مرة واحدة فقط).
Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);
  const body = await readBody(req);
  if (!body) return json({ error: "طلب غير صالح" }, 400);
  try {
    const code = clean(body.code, 16).replace(/\D/g, "");
    if (code.length !== 8) return json({ error: "أدخل رمز الربط المكوّن من 8 أرقام" }, 400);
    let playlist;
    try {
      playlist = validatePlaylist(body.playlist);
    } catch (e) {
      return json({ error: (e as Error).message }, 400);
    }
    const supa = db();
    const requestId = crypto.randomUUID();
    // انتقال ذري waiting -> pending، فلا يمكن إعادة استخدام الرمز.
    const { data, error } = await supa.from("remote_sessions")
      .update({ status: "pending", request_id: requestId })
      .eq("code_hash", await sha256(code))
      .eq("status", "waiting")
      .gt("expires_at", new Date().toISOString())
      .select("id");
    if (error) throw error;
    if (!data?.length) return json({ error: "رمز الربط غير صالح أو منتهي أو مستخدم" }, 404);

    const { error: e2 } = await supa.from("remote_playlists").insert({
      session_id: data[0].id,
      encrypted_payload: await encrypt(playlist),
    });
    if (e2) throw e2;
    return json({ ok: true, message: "تم إرسال القائمة. وافق على الطلب من شاشة التلفزيون." }, 202);
  } catch (e) {
    console.error("send-playlist:", (e as Error).message); // لا نسجّل بيانات الاشتراك
    return json({ error: "حدث خطأ داخلي" }, 500);
  }
});
