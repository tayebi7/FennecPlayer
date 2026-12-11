import express from 'express';
import helmet from 'helmet';
import rateLimit from 'express-rate-limit';
import pg from 'pg';
import crypto from 'node:crypto';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const { Pool } = pg;
const app = express();
const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PORT = Number(process.env.PORT || 3000);
const DATABASE_URL = process.env.DATABASE_URL;
const ENCRYPTION_KEY_B64 = process.env.PLAYLIST_ENCRYPTION_KEY || '';
const BASE_URL = (process.env.PUBLIC_BASE_URL || process.env.RENDER_EXTERNAL_URL || '').replace(/\/$/, '');
const PAIR_TTL_MINUTES = 10;

if (!DATABASE_URL) throw new Error('DATABASE_URL is required');
const encryptionKey = Buffer.from(ENCRYPTION_KEY_B64, 'base64');
if (encryptionKey.length !== 32) throw new Error('PLAYLIST_ENCRYPTION_KEY must be a base64-encoded 32-byte key');

const pool = new Pool({ connectionString: DATABASE_URL, ssl: process.env.PGSSL === 'disable' ? false : { rejectUnauthorized: false } });
app.disable('x-powered-by');
app.use(helmet({ contentSecurityPolicy: { directives: { defaultSrc: ["'self'"], scriptSrc: ["'self'"], styleSrc: ["'self'", "'unsafe-inline'"], imgSrc: ["'self'", 'data:'], connectSrc: ["'self'"] } } }));
app.use(express.json({ limit: '32kb' }));
app.use('/api', rateLimit({ windowMs: 60_000, limit: 60, standardHeaders: 'draft-7', legacyHeaders: false }));
app.use(express.static(path.join(__dirname, 'public'), { extensions: ['html'] }));

await pool.query(`
CREATE TABLE IF NOT EXISTS pairings (
  id UUID PRIMARY KEY,
  code_hash TEXT NOT NULL UNIQUE,
  device_token_hash TEXT NOT NULL,
  status TEXT NOT NULL CHECK (status IN ('waiting','pending','consumed','rejected','expired')),
  request_id UUID,
  encrypted_payload TEXT,
  expires_at TIMESTAMPTZ NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS pairings_device_token_idx ON pairings(device_token_hash);
CREATE INDEX IF NOT EXISTS pairings_expires_idx ON pairings(expires_at);
`);

function sha256(value) { return crypto.createHash('sha256').update(value).digest('hex'); }
function encrypt(value) {
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv('aes-256-gcm', encryptionKey, iv);
  const data = Buffer.concat([cipher.update(JSON.stringify(value), 'utf8'), cipher.final()]);
  return [iv.toString('base64'), cipher.getAuthTag().toString('base64'), data.toString('base64')].join('.');
}
function decrypt(value) {
  const [ivB64, tagB64, dataB64] = value.split('.');
  const decipher = crypto.createDecipheriv('aes-256-gcm', encryptionKey, Buffer.from(ivB64, 'base64'));
  decipher.setAuthTag(Buffer.from(tagB64, 'base64'));
  return JSON.parse(Buffer.concat([decipher.update(Buffer.from(dataB64, 'base64')), decipher.final()]).toString('utf8'));
}
function cleanText(value, max = 500) {
  if (typeof value !== 'string') return '';
  return value.trim().slice(0, max);
}
function validatePlaylist(input) {
  if (!input || typeof input !== 'object') throw new Error('بيانات القائمة غير صالحة');
  const name = cleanText(input.name, 80) || 'Fennec IPTV';
  const type = input.type === 'M3U' ? 'M3U' : input.type === 'XTREAM' ? 'XTREAM' : '';
  if (!type) throw new Error('نوع القائمة غير صالح');
  const server = cleanText(input.server, 1000);
  const username = cleanText(input.username, 200);
  const password = cleanText(input.password, 200);
  const m3uUrl = cleanText(input.m3uUrl, 4000);
  const validUrl = (raw) => {
    try { const u = new URL(raw); return ['http:', 'https:'].includes(u.protocol); } catch { return false; }
  };
  if (type === 'XTREAM') {
    if (!validUrl(server) || !username || !password) throw new Error('أدخل رابط السيرفر واسم المستخدم وكلمة المرور بشكل صحيح');
    return { name, type, server: server.replace(/\/$/, ''), username, password, m3uUrl: '' };
  }
  if (!validUrl(m3uUrl)) throw new Error('رابط M3U يجب أن يبدأ بـ http:// أو https://');
  return { name, type, server: '', username: '', password: '', m3uUrl };
}
function authToken(req) {
  const value = req.get('authorization') || '';
  if (!value.startsWith('Bearer ')) return null;
  return value.slice(7).trim();
}
function asyncRoute(fn) { return (req, res, next) => Promise.resolve(fn(req, res, next)).catch(next); }

app.get('/health', (_req, res) => res.json({ ok: true, service: 'fennec-remote-playlist' }));

app.post('/api/pairings/start', asyncRoute(async (_req, res) => {
  const id = crypto.randomUUID();
  const deviceToken = crypto.randomBytes(32).toString('base64url');
  const expiresAt = new Date(Date.now() + PAIR_TTL_MINUTES * 60_000);
  let code = '';
  for (let i = 0; i < 8; i++) code += crypto.randomInt(0, 10).toString();
  await pool.query(
    `INSERT INTO pairings(id, code_hash, device_token_hash, status, expires_at)
     VALUES($1,$2,$3,'waiting',$4)`,
    [id, sha256(code), sha256(deviceToken), expiresAt]
  );
  res.status(201).json({ pairingCode: code, deviceToken, expiresAt: expiresAt.toISOString(), pairUrl: `${BASE_URL}/pair?code=${code}` });
}));

app.post('/api/pairings/submit', asyncRoute(async (req, res) => {
  const code = cleanText(req.body?.code, 8).replace(/\D/g, '');
  if (code.length !== 8) return res.status(400).json({ error: 'أدخل رمز الربط المكوّن من 8 أرقام' });
  let playlist;
  try { playlist = validatePlaylist(req.body?.playlist); }
  catch (e) { return res.status(400).json({ error: e.message }); }
  const requestId = crypto.randomUUID();
  const encryptedPayload = encrypt(playlist);
  const result = await pool.query(
    `UPDATE pairings SET status='pending', request_id=$2, encrypted_payload=$3
     WHERE code_hash=$1 AND status='waiting' AND expires_at > NOW()
     RETURNING id`,
    [sha256(code), requestId, encryptedPayload]
  );
  if (!result.rowCount) return res.status(404).json({ error: 'رمز الربط غير صالح أو منتهي أو مستخدم' });
  res.status(202).json({ ok: true, message: 'تم إرسال القائمة. وافق على الطلب من شاشة التلفزيون.' });
}));

app.get('/api/pairings/status', asyncRoute(async (req, res) => {
  const token = authToken(req);
  if (!token || token.length < 30) return res.status(401).json({ error: 'Unauthorized' });
  const result = await pool.query(
    `SELECT status, request_id, expires_at, encrypted_payload FROM pairings
     WHERE device_token_hash=$1 ORDER BY created_at DESC LIMIT 1`, [sha256(token)]
  );
  if (!result.rowCount) return res.status(404).json({ error: 'جلسة الربط غير موجودة' });
  const row = result.rows[0];
  if (new Date(row.expires_at).getTime() <= Date.now() && ['waiting','pending'].includes(row.status)) {
    await pool.query(`UPDATE pairings SET status='expired', encrypted_payload=NULL WHERE device_token_hash=$1 AND status IN ('waiting','pending')`, [sha256(token)]);
    return res.json({ status: 'expired' });
  }
  let summary = null;
  if (row.status === 'pending' && row.encrypted_payload) {
    const p = decrypt(row.encrypted_payload);
    summary = { name: p.name, type: p.type };
  }
  res.json({ status: row.status, requestId: row.request_id, playlist: summary, expiresAt: row.expires_at });
}));

app.post('/api/pairings/approve', asyncRoute(async (req, res) => {
  const token = authToken(req);
  const requestId = cleanText(req.body?.requestId, 64);
  if (!token || !requestId) return res.status(400).json({ error: 'بيانات الموافقة غير مكتملة' });
  const result = await pool.query(
    `SELECT id, encrypted_payload FROM pairings
     WHERE device_token_hash=$1 AND request_id=$2 AND status='pending' AND expires_at > NOW() LIMIT 1`,
    [sha256(token), requestId]
  );
  if (!result.rowCount) return res.status(404).json({ error: 'طلب الربط غير موجود أو منتهي' });
  const playlist = decrypt(result.rows[0].encrypted_payload);
  const update = await pool.query(
    `UPDATE pairings SET status='consumed', encrypted_payload=NULL
     WHERE id=$1 AND status='pending' RETURNING id`, [result.rows[0].id]
  );
  if (!update.rowCount) return res.status(409).json({ error: 'تم استخدام الطلب مسبقاً' });
  res.json({ ok: true, playlist });
}));

app.post('/api/pairings/reject', asyncRoute(async (req, res) => {
  const token = authToken(req);
  const requestId = cleanText(req.body?.requestId, 64);
  if (!token || !requestId) return res.status(400).json({ error: 'بيانات غير مكتملة' });
  await pool.query(
    `UPDATE pairings SET status='rejected', encrypted_payload=NULL
     WHERE device_token_hash=$1 AND request_id=$2 AND status='pending'`, [sha256(token), requestId]
  );
  res.json({ ok: true });
}));

// Periodic cleanup: only hashes and encrypted payloads are stored; expired records are removed.
setInterval(() => pool.query(`DELETE FROM pairings WHERE expires_at < NOW() - INTERVAL '1 day'`).catch(() => {}), 60 * 60 * 1000).unref();

app.use((err, _req, res, _next) => {
  // Never log request bodies: they may contain IPTV credentials.
  console.error('API error:', err?.message || 'unknown');
  res.status(500).json({ error: 'حدث خطأ داخلي. حاول مرة أخرى.' });
});

app.listen(PORT, () => console.log(`Fennec Remote API listening on ${PORT}`));
