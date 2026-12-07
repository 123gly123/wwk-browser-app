// 0.52：用最小 DOM stub 真跑官网脚本的两个分支，验证「受限环境不白等」不是文案而是真逻辑。
const fs = require('fs');
const src = fs.readFileSync('/data/workspace/_t52/check_full.js', 'utf8');

function makeEl(id) {
  return {
    id, style: {}, textContent: '', value: '', disabled: false, handlers: {},
    addEventListener(t, f) { this.handlers[t] = f; },
    click() { if (this.handlers.click) this.handlers.click({ preventDefault() { this.prevented = true; } }); },
    appendChild() {}, removeChild() {}, select() {}, setAttribute() {}, getAttribute() { return ''; },
  };
}
function run(ua) {
  const els = {};
  const get = id => (els[id] || (els[id] = makeEl(id)));
  // 让脚本走「有内嵌数据」分支，绑定 btnEmbed 的点击逻辑
  get('apk-data').textContent = 'UEsDBAAAAAAAAAAAAIQAAAAAAAAAAAAAAAAAAAAA';
  let blobCount = 0, copied = '', prevented = 0, navigated = '';
  const doc = {
    getElementById: get,
    createElement(tag) { return makeEl('<' + tag + '>'); },
    body: { appendChild() {}, removeChild() {} },
    execCommand() { return true; },
  };
  const nav = { userAgent: ua, clipboard: { writeText(t) { copied = t; } } };
  const loc = { href: 'https://example.github.io/repo/index.html' };
  const URLStub = {
    createObjectURL() { blobCount++; return 'blob:wwj/1'; },
    revokeObjectURL() {},
  };
  const sandbox = {
    document: doc, navigator: nav, location: loc, window: { location: loc },
    URL: URLStub, Blob: function () {}, atob: () => 'PK', Uint8Array,
    encodeURIComponent, decodeURIComponent, setTimeout: () => 0,
    console, Math, String, Array, Object, RegExp, Error, Date,
  };
  sandbox.window.document = doc;
  const vm = require('vm');
  vm.createContext(sandbox);
  vm.runInContext(src, sandbox);
  return {
    gateShown: get('envGate').style.display === 'block',
    embedLabel: get('btnEmbed').textContent,
    clickEmbed() { get('btnEmbed').click(); },
    clickDirect() { get('btnDirect').click(); },
    clickCustom() { get('baseUrl').value = 'https://cdn.example.com/app/'; get('btnCustom').click(); },
    state: () => ({ blobCount, copied, prevented, navigated, embedMsg: get('embedMsg').textContent, gateMsg: get('gateMsg').textContent }),
    get,
  };
}

const wx = run('Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 MicroMessenger/8.0.40');
wx.clickEmbed();
wx.clickDirect();
wx.clickCustom();
const w = wx.state();
console.log('[受限环境] gate 显示:', wx.gateShown);
console.log('[受限环境] 主按钮文案:', wx.embedLabel);
console.log('[受限环境] Blob 生成次数:', w.blobCount, '| 复制内容:', w.copied.slice(0, 70));
console.log('[受限环境] 提示:', w.gateMsg.slice(0, 60));

const chrome = run('Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36');
chrome.clickEmbed();
const c = chrome.state();
console.log('[系统浏览器] gate 显示:', chrome.gateShown);
console.log('[系统浏览器] Blob 生成次数:', c.blobCount);
console.log('[系统浏览器] 状态文案:', c.embedMsg.slice(0, 90));

const okA = wx.gateShown && w.blobCount === 0 && w.copied.indexOf('http') === 0 && w.gateMsg.length > 0;
const okB = !chrome.gateShown && c.blobCount === 1 && c.embedMsg.indexOf('无法确认') >= 0;
console.log('\n结果:', okA && okB ? 'PASS（受限不白等 / 系统浏览器仍可本地生成）' : 'FAIL');
if (!(okA && okB)) process.exit(1);
