// A minimal DOM for the script of the phone page served by AddonConfigServer.
import vm from 'node:vm';

const escapeText = (s) => String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');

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

/** Runs the page's script; its functions and state are on the returned page. */
export function runPageScript(html, fetch) {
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
    fetch,
    AbortController,
    setTimeout: (fn, ms) => setTimeout(fn, ms).unref(),
    clearTimeout,
    setInterval: (fn, ms) => setInterval(fn, ms).unref(),
    clearInterval,
    console
  });

  const script = [...html.matchAll(/<script>([\s\S]*?)<\/script>/g)]
    .map((m) => m[1])
    .find((s) => s.includes('function loadState'));
  vm.runInContext(script, page);
  return { page, elements };
}
