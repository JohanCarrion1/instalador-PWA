const assert = require('assert');
const vm = require('vm');
const src = require('fs').readFileSync(__dirname + '/../app/src/main/assets/adblock.js', 'utf8');
const ctx = vm.createContext({ location: { hostname: 'm.youtube.com' }, setInterval() {}, document: {} });
ctx.window = ctx;
ctx.__TUBE_RULES = JSON.parse(require('fs').readFileSync(__dirname + '/../app/src/main/assets/rules.json', 'utf8'));
vm.runInContext(src, ctx);
assert.strictEqual(vm.runInContext(`JSON.stringify(JSON.parse('{"adPlacements":[1],"playerAds":[1],"v":2}'))`, ctx), '{"v":2}');
assert.strictEqual(vm.runInContext(`window.ytInitialPlayerResponse={adSlots:[1],id:'x'};JSON.stringify(ytInitialPlayerResponse)`, ctx), '{"id":"x"}');
console.log('ok');

ctx.location.hostname = 'music.youtube.com';
ctx.__tubeBlock = false;
vm.runInContext(src, ctx);
assert.strictEqual(vm.runInContext(`JSON.stringify(JSON.parse('{"data":{"playerResponse":{"adSlots":[1],"streamingData":{"ok":true}}}}'))`,ctx),
  '{"data":{"playerResponse":{"streamingData":{"ok":true}}}}');
assert(ctx.__TUBE_RULES.hide.includes('ytmusic-ad-slot-renderer'));
