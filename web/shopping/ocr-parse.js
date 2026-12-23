/* Turns text read from a recipe screenshot into a title + ingredient items.
   Input: array of text lines in reading order. Output: {title, items:[{name, note}]} */
(function (root) {
  const FRAC = "½⅓⅔¼¾⅛⅜⅝⅞";
  const BULLET = new RegExp("^\\s*(?:[•·●○◦▪■□‣⁃∙*–-]|[oOeC0◯](?=\\s+[\\d" + FRAC + "]))\\s*");
  const JUNK = /^(ingredients|directions|instructions|method|original recipe|keep screen awake|jump to|print|save|rate|share|nutrition|gather all|\d+\/?\d*\s*x|[½¼]\s*x)\b/i;
  const QTY = new RegExp("^(?:\\d|[" + FRAC + "]|(?:a|an|one|two|three|four|five|six|seven|eight|nine|ten|twelve|half|a few|pinch|dash|handful)\\b)", "i");
  const JOINER = /(?:[,(&/+–-]|\b(?:and|or|with|plus|of|for))$/i;

  function isItemStart(l) { return BULLET.test(l) || QTY.test(l); }
  function stripBullet(l) { return l.replace(BULLET, "").trim(); }
  function isHeader(l) {
    if (/\d/.test(l) || l.length > 32) return false;
    const words = l.split(/\s+/);
    return words.length <= 4 && /^[A-ZÄÖÜ]/.test(l) && !/[.:]$/.test(l) || /:$/.test(l);
  }

  function parse(lines) {
    const clean = lines
      .map(l => String(l).replace(/\s+/g, " ").trim())
      .filter(l => l && /[A-Za-zÀ-ÿ]/.test(l) && !JUNK.test(l));
    let i = 0;
    const lead = [];
    while (i < clean.length && !isItemStart(clean[i])) lead.push(clean[i++]);
    let title = lead[0] || "";
    let rest = lead.slice(1);
    // A title that wraps: "Savory Corn Pudding with Bacon, Jalapeños &" + "Pepper Jack — 8 servings"
    if (rest.length && (JOINER.test(title) || /—|servings|people|serves|yield|shopping list/i.test(rest[0]))) {
      title = title + " " + rest[0];
      rest = rest.slice(1);
    }
    let section = rest.length ? rest[rest.length - 1].replace(/:$/, "") : "";
    const items = [];
    for (; i < clean.length; i++) {
      const l = clean[i];
      const prev = items[items.length - 1];
      if (BULLET.test(l) || QTY.test(l)) { items.push({ name: stripBullet(l), note: section }); continue; }
      if (prev && (/^[(a-zäöüß]/.test(l) || JOINER.test(prev.name))) { prev.name += " " + l; continue; }
      if (isHeader(l)) { section = l.replace(/:$/, ""); continue; }
      items.push({ name: l, note: section });
    }
    items.forEach(it => { it.name = it.name.replace(/\s+([),])/g, "$1").replace(/\(\s+/g, "(").trim(); });
    return { title: title.trim() || "Recipe from photo", items: items.filter(it => it.name.length > 1) };
  }

  /* ML Kit result -> lines in reading order (top to bottom, then left to right). */
  function linesFromMlKit(res) {
    const out = [];
    for (const b of (res && res.blocks) || []) for (const l of b.lines || []) out.push(l);
    if (!out.length) return String((res && res.text) || "").split(/\n+/);
    out.sort((a, b) => {
      const ay = a.boundingBox ? a.boundingBox.top : 0, by = b.boundingBox ? b.boundingBox.top : 0;
      const ah = a.boundingBox ? a.boundingBox.bottom - a.boundingBox.top : 20;
      if (Math.abs(ay - by) > ah * 0.5) return ay - by;
      return (a.boundingBox ? a.boundingBox.left : 0) - (b.boundingBox ? b.boundingBox.left : 0);
    });
    return out.map(l => l.text);
  }

  const api = { parse, linesFromMlKit };
  if (typeof module !== "undefined") module.exports = api; else root.OcrParse = api;
})(this);
