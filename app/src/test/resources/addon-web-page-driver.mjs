// Runs the script of the phone page served by AddonConfigServer against a minimal DOM: opens the
// first folder, clicks a catalog in the picker, then saves.
// Usage: node addon-web-page-driver.mjs <server url> <picker label>
// Prints {"rows": [source row labels], "added": [labels the picker marks as added]}.
import vm from 'node:vm';

const [baseUrl, label] = process.argv.slice(2);

const escapeText = (s) => String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
const unescapeText = (s) =>
  s.replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&amp;/g, '&');

class FakeElement {
  constructor() {
    this.style = {};
    this.children = [];
    this.html = '';
    this.classList = { add() {}, remove() {}, toggle() {}, contains: () => false };
  }
  get innerHTML() { return this.html + this.children.map((c) => c.innerHTML).join(''); }
  set innerHTML(value) { this.html = value; this.children = []; }
  set textContent(value) { this.innerHTML = escapeText(value); }
  appendChild(child) { this.children.push(child); return child; }
  addEventListener() {}
  setAttribute() {}
  querySelector() { return null; }
  querySelectorAll() { return []; }
}

const elements = new Map();
const page = vm.createContext({
  document: {
    getElementById(id) {
      if (!elements.has(id)) elements.set(id, new FakeElement());
      return elements.get(id);
    },
    createElement: () => new FakeElement(),
    querySelectorAll: () => []
  },
  fetch: (path, options) => fetch(baseUrl + path, options),
  AbortController,
  setTimeout: (fn, ms) => setTimeout(fn, ms).unref(),
  clearTimeout,
  setInterval: (fn, ms) => setInterval(fn, ms).unref(),
  clearInterval,
  console
});

const html = await (await fetch(baseUrl + '/')).text();
const script = [...html.matchAll(/<script>([\s\S]*?)<\/script>/g)]
  .map((m) => m[1])
  .find((s) => s.includes('function loadState'));
vm.runInContext(script, page);

for (let i = 0; page.collections.length === 0; i++) {
  if (i === 200) throw new Error('the page did not load its state');
  await new Promise((resolve) => setTimeout(resolve, 50));
}
page.toggleCollectionExpand(0);
page.toggleFolderExpand(0, 0);

const PICKER = 'id="src-list-0-0"';
const collectionsHtml = () => elements.get('collectionsList').innerHTML;
const pickerItems = () =>
  [...collectionsHtml().split(PICKER)[1]
    .matchAll(/<div class="source-item" data-label="([^"]*)"([^>]*)>([\s\S]*?)<\/div>/g)]
    .map(([, itemLabel, attributes, body]) => ({
      label: unescapeText(itemLabel),
      onclick: attributes.match(/onclick="([^"]*)"/)?.[1],
      added: body.includes('>Added<')
    }));

const item = pickerItems().find((i) => i.label === label);
if (!item?.onclick) throw new Error('not in the picker: ' + label);
vm.runInContext(unescapeText(item.onclick), page);

const rows = [...collectionsHtml().split(PICKER)[0].matchAll(/<span class="source-label">([^<]*)</g)]
  .map((m) => unescapeText(m[1]));
const added = pickerItems().filter((i) => i.added).map((i) => i.label);

await page.saveChanges();
console.log(JSON.stringify({ rows, added }));
