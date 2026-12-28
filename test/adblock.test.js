const assert = require('assert');
const vm = require('vm');
const src = require('fs').readFileSync(__dirname + '/../app/src/main/assets/adblock.js', 'utf8');
const ctx = vm.createContext({ location: { hostname: 'm.youtube.com' }, setInterval() {}, document: {} });
ctx.window = ctx;
vm.runInContext(src, ctx);
assert.strictEqual(vm.runInContext(`JSON.stringify(JSON.parse('{"adPlacements":[1],"playerAds":[1],"v":2}'))`, ctx), '{"v":2}');
assert.strictEqual(vm.runInContext(`window.ytInitialPlayerResponse={adSlots:[1],id:'x'};JSON.stringify(ytInitialPlayerResponse)`, ctx), '{"id":"x"}');
console.log('ok');
