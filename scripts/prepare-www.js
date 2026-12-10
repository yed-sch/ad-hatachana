// Copies the web app into www/ (the Capacitor webDir). The service worker and manifest are not needed inside the native app.
const fs = require('fs'), path = require('path');
const out = path.join(__dirname, '..', 'www');
fs.rmSync(out, { recursive: true, force: true });
fs.mkdirSync(out, { recursive: true });
for (const f of ['index.html', 'icon.svg', 'icon-192.png', 'icon-512.png']) {
  fs.copyFileSync(path.join(__dirname, '..', f), path.join(out, f));
}
// Native shell: ship the Capacitor runtime so window.Capacitor.registerPlugin exists, and load it before the app script.
fs.copyFileSync(path.join(__dirname, '..', 'node_modules', '@capacitor', 'core', 'dist', 'capacitor.js'), path.join(out, 'capacitor.js'));
const f = path.join(out, 'index.html');
const html = fs.readFileSync(f, 'utf8');
const marker = '<script src="https://cdnjs.cloudflare.com/ajax/libs/leaflet';
if (!html.includes(marker)) throw new Error('leaflet script tag not found');
fs.writeFileSync(f, html.replace(marker, '<script src="capacitor.js"></script>\n' + marker));
console.log('www ready');
