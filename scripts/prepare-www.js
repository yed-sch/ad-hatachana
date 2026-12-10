// Copies the web app into www/ (the Capacitor webDir). The service worker and manifest are not needed inside the native app.
const fs = require('fs'), path = require('path');
const out = path.join(__dirname, '..', 'www');
fs.rmSync(out, { recursive: true, force: true });
fs.mkdirSync(out, { recursive: true });
for (const f of ['index.html', 'icon.svg', 'icon-192.png', 'icon-512.png']) {
  fs.copyFileSync(path.join(__dirname, '..', f), path.join(out, f));
}
console.log('www ready');
