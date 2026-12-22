const fs = require('node:fs');
const assert = require('node:assert/strict');
const src = fs.readFileSync('app.jsx','utf8');
assert.match(src,/const INITIAL_FOLDERS = \[\{id: UNGROUPED_FOLDER_ID, name:'Løse strømmer', feeds:\[\]\}\];/);
for(const name of fs.readdirSync('../assets/akkar')) {
  assert.match(name,/^[\w-]+\.(png|css|webmanifest|js|html)$/);
  if (name.endsWith('.png')||name==='vendor.js')continue;
  const content=fs.readFileSync('../assets/akkar/'+name,'utf8');
  assert(!(/feed-ino-|allorigins\.win|corsproxy\.io|api\.rss2json|codetabs\.com|192\.168\.\d+\.|https?:\/\/[^\s"'<>]+\.rss\b/i).test(content.replace(/\x24\{[^}]+\}/g," ")), "Unexpected feed or proxy in "+name);
}
console.log('Empty subscription defaults and public asset checks OK');

