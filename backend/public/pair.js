'use strict';
const qs = new URLSearchParams(location.search);
const codeInput = qs.get('code') || '';
const codeBox = document.getElementById('codeBox');
const form = document.getElementById('form');
const type = document.getElementById('type');
const message = document.getElementById('message');
const submit = document.getElementById('submit');
codeBox.textContent = codeInput.replace(/\D/g, '').slice(0, 8) || 'أدخل الرمز على التلفزيون';
type.addEventListener('change', () => {
  const isXtream = type.value === 'XTREAM';
  document.getElementById('xtream').classList.toggle('hidden', !isXtream);
  document.getElementById('m3u').classList.toggle('hidden', isXtream);
});
form.addEventListener('submit', async (event) => {
  event.preventDefault();
  const code = codeInput.replace(/\D/g, '').slice(0, 8);
  if (code.length !== 8) { message.textContent = 'رمز الربط غير موجود في الرابط. امسح QR من جديد.'; return; }
  const playlist = { name: document.getElementById('name').value.trim(), type: type.value };
  if (type.value === 'XTREAM') Object.assign(playlist, {
    server: document.getElementById('server').value.trim(),
    username: document.getElementById('username').value.trim(),
    password: document.getElementById('password').value
  });
  else playlist.m3uUrl = document.getElementById('m3uUrl').value.trim();
  submit.disabled = true; message.textContent = 'جاري إرسال البيانات بشكل مشفر...';
  try {
    const response = await fetch('/api/pairings/submit', { method:'POST', headers:{'Content-Type':'application/json'}, body:JSON.stringify({code, playlist}) });
    const data = await response.json();
    if (!response.ok) throw new Error(data.error || 'تعذر إرسال القائمة');
    form.reset();
    message.textContent = data.message || 'تم الإرسال. أكّد الطلب من التلفزيون.';
  } catch (error) { message.textContent = error.message || 'فشل الاتصال. حاول مجدداً.'; }
  finally { submit.disabled = false; }
});
