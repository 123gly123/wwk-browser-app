// 0.51 ⑮：用最小 DOM stub 真跑 MediaSniff.scanJs()，验证「嗅到 MP4」不是文案而是真逻辑。
const fs = require('fs');
const vm = require('vm');
const src = fs.readFileSync('/data/workspace/_t53/scan53.js', 'utf8');

function el(attrs) {
  return {
    attrs, currentSrc: attrs.currentSrc || '',
    getAttribute(k) { return this.attrs[k] || ''; },
  };
}
function run() {
  const found = { json: '', opaque: [], html: '' };
  const videos = [
    el({ src: 'https://cdn.example.com/a.mp4?token=1', currentSrc: 'https://cdn.example.com/a.mp4?token=1' }),
    el({ 'data-src': '/b.webm', poster: '/poster.jpg' }),
    el({ src: 'blob:https://cdn.example.com/9f2' }),
  ];
  const links = [
    el({ href: 'https://cdn.example.com/c.mp4' }),
    el({ href: '/live.m3u8' }),
    el({ href: 'https://example.com/about.html' }),
  ];
  const res = [
    { name: 'https://cdn.example.com/seg0.ts' },
    { name: 'https://cdn.example.com/bg.css' },
    { name: 'https://cdn.example.com/a.mp4?token=1' }, // 与 video src 重复
    { name: 'data:image/png;base64,AAAA' },
  ];
  const doc = {
    querySelectorAll(sel) {
      if (sel === 'video,audio,source') return videos;
      if (sel === 'a[href]') return links;
      return [];
    },
    documentElement: { outerHTML: '<html><video src="/d.mp4"></video></html>' },
  };
  const loc = { protocol: 'https:', href: 'https://example.com/watch/123' };
  const win = {
    WWJMedia: {
      onFound(j) { found.json = j; },
      onHtml(h) { found.html = h; },
      onOpaque(u) { found.opaque.push(u); },
    },
  };
  const sandbox = {
    document: doc, location: loc, window: win,
    // 浏览器里 window.WWJMedia 同时也是顶层全局变量；stub 要一并给，否则脚本里的裸 WWJMedia 会 ReferenceError
    WWJMedia: win.WWJMedia,
    performance: { getEntriesByType: () => res },
    URL: URL, JSON, console, String, Array, Object, RegExp, Error,
  };
  vm.createContext(sandbox);
  vm.runInContext(src, sandbox);
  return found;
}

const f = run();
const list = JSON.parse(f.json);
const urls = list.map(x => x.u);
console.log('采集总数:', list.length);
console.log('URL 列表:');
urls.forEach(u => console.log('  -', u));
console.log('opaque(blob/data) 上报:', f.opaque);
console.log('outerHTML 回传:', f.html.slice(0, 60));

const checks = {
  'video src 抓到': urls.includes('https://cdn.example.com/a.mp4?token=1'),
  '相对 data-src 转成绝对': urls.includes('https://example.com/b.webm'),
  'poster 抓到': urls.includes('https://example.com/poster.jpg'),
  'a[href] 的 mp4 抓到': urls.includes('https://cdn.example.com/c.mp4'),
  'a[href] 的 m3u8 抓到': urls.includes('https://example.com/live.m3u8'),
  'a[href] 普通网页不抓': !urls.includes('https://example.com/about.html'),
  'performance 资源抓到': urls.includes('https://cdn.example.com/seg0.ts'),
  'performance 里 css 也抓到(留给 Java 过滤)': urls.includes('https://cdn.example.com/bg.css'),
  '重复 URL 去重': urls.filter(u => u === 'https://cdn.example.com/a.mp4?token=1').length === 1,
  'blob: 不进列表、只上报 opaque': !urls.some(u => u.startsWith('blob:')) && f.opaque.length >= 1,
  'data: 不进列表': !urls.some(u => u.startsWith('data:')),
  'outerHTML 回传给老抽取器': f.html.includes('/d.mp4'),
  '只上报、不自动下载': !src.includes('download') && !src.includes('.click()'),
};
let fail = 0;
for (const [k, v] of Object.entries(checks)) { console.log((v ? '  ✓ ' : '  ✗ ') + k); if (!v) fail++; }
console.log('\n结果:', fail === 0 ? 'PASS（三路采集真跑通过）' : 'FAIL ' + fail);
if (fail) process.exit(1);
