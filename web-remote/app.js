'use strict';
const $ = (id) => document.getElementById(id);
const BASE = (window.FENNEC_CONFIG && window.FENNEC_CONFIG.SUPABASE_URL || '').replace(/\/$/, '');
let type = 'XTREAM';

const qc = new URLSearchParams(location.search).get('code');
if (qc) $('code').value = qc.replace(/\D/g, '').slice(0, 8);
$('code').addEventListener('input', (e) => {
  const d = e.target.value.replace(/\D/g, '').slice(0, 8);
  e.target.value = d.length > 4 ? d.slice(0, 4) + ' ' + d.slice(4) : d;
});
function setType(t) {
  type = t;
  $('tabX').classList.toggle('on', t === 'XTREAM');
  $('tabM').classList.toggle('on', t === 'M3U');
  $('xtream').hidden = t !== 'XTREAM';
  $('m3u').hidden = t !== 'M3U';
}
$('tabX').onclick = () => setType('XTREAM');
$('tabM').onclick = () => setType('M3U');

function show(text, ok) {
  const m = $('msg');
  m.hidden = false;
  m.className = 'msg ' + (ok ? 'ok' : 'err');
  m.textContent = text;
}

$('form').addEventListener('submit', async (ev) => {
  ev.preventDefault();
  const code = $('code').value.replace(/\D/g, '');
  if (code.length !== 8) return show('أدخل رمز الربط المكوّن من 8 أرقام', false);
  const playlist = { name: $('name').value.trim() || 'Fennec IPTV', type };
  if (type === 'XTREAM') {
    playlist.server = $('server').value.trim();
    playlist.username = $('username').value.trim();
    playlist.password = $('password').value;
  } else {
    playlist.m3uUrl = $('m3uUrl').value.trim();
  }
  $('send').disabled = true;
  show('جاري الإرسال بشكل مشفّر…', true);
  try {
    const r = await fetch(BASE + '/functions/v1/send-playlist', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ code, playlist }),
    });
    const d = await r.json().catch(() => ({}));
    if (!r.ok) throw new Error(d.error || 'تعذر إرسال القائمة');
    $('password').value = '';
    show((d.message || 'تم الإرسال') + ' ✅', true);
  } catch (e) {
    show(e.message || 'فشل الاتصال. حاول مجدداً.', false);
  } finally {
    $('send').disabled = false;
  }
});
