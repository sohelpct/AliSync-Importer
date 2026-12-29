package com.alisync.importer

object CaptureScript {
    val JS: String = """
(function(){
  var sent = false;
  var host = String(location.hostname || "").toLowerCase();
  var isAmz = /(^|\.)amazon\.(com|ca|com\.mx|com\.br|co\.uk|de|fr|it|es|nl|se|pl|be|ie|co\.za|in|co\.jp|com\.au|sg|ae|sa|eg|com\.tr|cn)${'$'}/i.test(host);

  function finishRaw(obj) {
    if (sent) return;
    sent = true;
    try {
      AndroidBridge.onCaptured(JSON.stringify(obj));
    } catch (e) {
      AndroidBridge.onCaptureError(String(e && e.message ? e.message : e));
    }
  }
  function finish(payload, html) {
    finishRaw({ source: "aliexpress", url: location.href, payload: payload, html: html });
  }

  /* ---------------- Amazon capture (exact v1.11.0 desktop flow) ---------------- */
  if (isAmz) {
    function amzSlim() {
      var d = document.documentElement.cloneNode(true);
      d.querySelectorAll("script").forEach(function(s) {
        if (!/colorImages|dimensionValuesDisplayData|variationValues|parentAsin/.test(s.textContent || "")) s.remove();
      });
      d.querySelectorAll("style,svg,noscript,iframe,link,video,canvas").forEach(function(n) { n.remove(); });
      var html = d.outerHTML
        .replace(/ (?:data-csa|data-a-popover|data-a-dynamic-image|data-action|data-thumb|data-ux|data-feature|data-dp|data-card)[a-z0-9-]*="[^"]*"/g, "")
        .replace(/<!--[\s\S]*?-->/g, "");
      var safeUrl = String(location.href || "").replace(/[<>"\r\n]/g, "");
      return "<!-- saved from url=(0000)" + safeUrl + " -->\n" + html;
    }
    var amzH = Math.max((document.body && document.body.scrollHeight) || 0, 2600);
    try { window.scrollTo(0, amzH * 0.55); } catch (e) {}
    setTimeout(function() {
      try { window.scrollTo(0, amzH); } catch (e) {}
      setTimeout(function() {
        try { window.scrollTo(0, 0); } catch (e) {}
        if (!document.querySelector("#voyager-ns-desktop-side-sheet-content table")) {
          var b = Array.prototype.filter.call(document.querySelectorAll("a,button,span"), function(e) {
            return (e.textContent || "").trim() === "See all product specifications";
          }).pop();
          if (b) { try { b.click(); } catch (err) {} }
        }
        setTimeout(function() {
          finishRaw({ source: "amazon", url: location.href, html: amzSlim() });
        }, 1600);
      }, 1000);
    }, 1000);
    return;
  }

  /* ---------------- AliExpress capture ---------------- */
  function clean(s) {
    return String(s || "").replace(/[\u200E\u200F\u00A0]/g, " ").replace(/\s+/g, " ").trim();
  }
  function cleanTitle(s) {
    var t = clean(s);
    t = t.replace(/\s*[-|]\s*AliExpress(?:\s+\d+)?\s*${'$'}/i, "");
    t = t.replace(/^AliExpress\s*[-:|]\s*/i, "");
    t = clean(t);
    if (!t || /^(aliexpress|home|shopping|loading|404|error|verify|captcha|security verification)${'$'}/i.test(t)) return "";
    if (t.length < 4) return "";
    return t;
  }
  function normImg(u) {
    u = String(u || "").trim();
    if (!u || /^data:/i.test(u)) return "";
    if (u.indexOf("//") === 0) u = "https:" + u;
    if (!/^https?:\/\//i.test(u)) return "";
    u = u.replace(/\.(jpg|jpeg|png|webp)_\d+x\d+[^\/]*${'$'}/i, ".${'$'}1")
         .replace(/_\d+x\d+(?:q\d+)?\.(jpg|jpeg|png|webp)(?:_\.(?:avif|webp))?${'$'}/i, ".${'$'}1")
         .replace(/_\.avif${'$'}/i, "").replace(/_\.webp${'$'}/i, "")
         .replace(/(\/kf\/[A-Za-z0-9]+)\/[^\/]+\.(jpg|jpeg|png|webp)${'$'}/i, "${'$'}1.${'$'}2");
    return u;
  }
  function parseMoney(t) {
    var s = String(t || "").replace(/,/g, "").replace(/\s*\.\s*/g, ".").replace(/(\${'$'}|€|£)\s+/g, "${'$'}1");
    var m = s.match(/(?:US\s*\${'$'}|\${'$'}|USD\s*)([0-9]+(?:\.[0-9]{1,2})?)/i);
    if (m) return parseFloat(m[1]);
    m = s.match(/(?:€|£)\s*([0-9]+(?:\.[0-9]{1,2})?)/);
    if (m) return parseFloat(m[1]);
    m = s.match(/([0-9]+\.[0-9]{1,2})/);
    if (m) return parseFloat(m[1]);
    return 0;
  }
  function stripJunk(h) {
    return String(h || "")
      .replace(/<style\b[^>]*>[\s\S]*?<\/style>/gi, "")
      .replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi, "")
      .trim();
  }
  function isProductState(o) {
    return o && typeof o === "object" && (
      o.productInfoComponent || o.skuComponent || o.priceComponent ||
      o.imageComponent || o.productPropComponent ||
      o.titleModule || o.skuModule || o.priceModule ||
      o.imageModule || o.specsModule ||
      o.subject || o.skuPriceList || o.productSKUPropertyList || o.imagePathList
    );
  }
  function hasRichState(o) {
    return o && typeof o === "object" && (
      o.productInfoComponent || o.skuComponent || (o.priceComponent && o.imageComponent) ||
      o.titleModule || o.skuModule || (o.priceModule && o.imageModule)
    );
  }
  function deepFindState(root, depth, seen) {
    if (!root || typeof root !== "object" || depth > 7) return null;
    if (seen.indexOf(root) >= 0) return null;
    seen.push(root);
    if (hasRichState(root)) return root;
    if (root.data && typeof root.data === "object" && hasRichState(root.data)) return root.data;
    var keys = Object.keys(root);
    for (var i = 0; i < keys.length && i < 60; i++) {
      var k = keys[i];
      if (k === "window" || k === "document" || k === "parent" || k === "top" || k === "self") continue;
      var v;
      try { v = root[k]; } catch (e) { continue; }
      if (v && typeof v === "object") {
        var found = deepFindState(v, depth + 1, seen);
        if (found) return found;
      }
    }
    return null;
  }
  function extractJsonAfter(src, marker) {
    var idx = src.indexOf(marker);
    if (idx < 0) return null;
    var start = src.indexOf("{", idx + marker.length);
    if (start < 0 || start - idx > marker.length + 40) return null;
    var depth = 0, inStr = false, q = "";
    for (var i = start; i < src.length; i++) {
      var c = src.charAt(i);
      if (inStr) {
        if (c === "\\") i++;
        else if (c === q) inStr = false;
      } else if (c === '"' || c === "'") {
        inStr = true; q = c;
      } else if (c === "{") {
        depth++;
      } else if (c === "}") {
        depth--;
        if (depth === 0) {
          try { return JSON.parse(src.slice(start, i + 1)); } catch (e) { return null; }
        }
      }
    }
    return null;
  }
  function getStructuredState() {
    var dc = (window._d_c_ && window._d_c_.DCData && typeof window._d_c_.DCData === "object") ? window._d_c_.DCData : null;
    var globals = [
      window.runParams,
      window._init_data_,
      window.__AER_DATA__,
      window.__INIT_DATA__,
      window.__INITIAL_STATE__,
      window.__NEXT_DATA__,
      window.pageData,
      dc
    ];
    for (var g = 0; g < globals.length; g++) {
      var obj = globals[g];
      if (!obj || typeof obj !== "object") continue;
      if (obj.data && isProductState(obj.data)) return obj.data;
      if (isProductState(obj)) return obj;
      var nested = deepFindState(obj, 0, []);
      if (nested) return nested;
    }
    var scripts = document.querySelectorAll("script:not([src])");
    var markers = ["window.runParams =", "window.runParams=", "_init_data_ =", "_init_data_=", "__AER_DATA__ =", "__AER_DATA__=", "DCData =", "DCData=", "data:"];
    for (var s = 0; s < scripts.length; s++) {
      var txt = scripts[s].textContent || "";
      if (txt.length < 40) continue;
      if (txt.indexOf("productInfoComponent") < 0 && txt.indexOf("skuComponent") < 0 && txt.indexOf("imagePathList") < 0 && txt.indexOf("skuModule") < 0 && txt.indexOf("priceModule") < 0 && txt.indexOf("skuPriceList") < 0) continue;
      for (var m = 0; m < markers.length; m++) {
        var parsed = extractJsonAfter(txt, markers[m]);
        if (parsed) {
          if (parsed.data && isProductState(parsed.data)) return parsed.data;
          if (isProductState(parsed)) return parsed;
        }
      }
    }
    return {};
  }
  function scanScriptPrice() {
    var patterns = [
      /"minActivityAmount"\s*:\s*\{[^}]{0,120}?"value"\s*:\s*([0-9]+(?:\.[0-9]{1,2})?)/i,
      /"skuActivityAmount"\s*:\s*\{[^}]{0,120}?"value"\s*:\s*([0-9]+(?:\.[0-9]{1,2})?)/i,
      /"activityAmount"\s*:\s*\{[^}]{0,120}?"value"\s*:\s*([0-9]+(?:\.[0-9]{1,2})?)/i,
      /"discountPrice"[\s\S]{0,200}?"minAmount"\s*:\s*\{[^}]{0,120}?"value"\s*:\s*([0-9]+(?:\.[0-9]{1,2})?)/i,
      /"formatedActivityPrice"\s*:\s*"([^"]{1,40})"/i,
      /"targetSalePrice"\s*:\s*"?([0-9]+(?:\.[0-9]{1,2})?)"?/i,
      /"minAmount"\s*:\s*\{[^}]{0,120}?"value"\s*:\s*([0-9]+(?:\.[0-9]{1,2})?)/i,
      /"skuAmount"\s*:\s*\{[^}]{0,120}?"value"\s*:\s*([0-9]+(?:\.[0-9]{1,2})?)/i,
      /"formatedPrice"\s*:\s*"([^"]{1,40})"/i,
      /"minPrice"\s*:\s*"?([0-9]+(?:\.[0-9]{1,2})?)"?/i,
      /"salePrice"\s*:\s*"?([0-9]+(?:\.[0-9]{1,2})?)"?/i
    ];
    var scripts = document.querySelectorAll("script:not([src])");
    for (var p = 0; p < patterns.length; p++) {
      for (var s = 0; s < scripts.length; s++) {
        var txt = scripts[s].textContent || "";
        if (txt.length < 30 || txt.length > 1500000) continue;
        var m = txt.match(patterns[p]);
        if (m) {
          var v = parseMoney(m[1]);
          if (v > 0 && v < 100000) return v;
        }
      }
    }
    return 0;
  }
  function isStrikethrough(el) {
    var cur = el;
    for (var d = 0; d < 4 && cur && cur.nodeType === 1; d++) {
      var tag = cur.tagName;
      if (tag === "S" || tag === "DEL" || tag === "STRIKE") return true;
      try {
        var cs = window.getComputedStyle(cur);
        if (cs && (cs.textDecorationLine || cs.textDecoration || "").indexOf("line-through") >= 0) return true;
      } catch (e) {}
      cur = cur.parentElement;
    }
    return false;
  }
  function maxFontSize(el) {
    var best = 0;
    try {
      var s0 = parseFloat(window.getComputedStyle(el).fontSize || "0");
      if (s0 > best) best = s0;
      var ch = el.querySelectorAll("span, b, strong, em, i");
      for (var i = 0; i < ch.length && i < 12; i++) {
        var si = parseFloat(window.getComputedStyle(ch[i]).fontSize || "0");
        if (si > best) best = si;
      }
    } catch (e) {}
    return best;
  }
  function scanVisualPrice() {
    var bestPrice = 0, bestScore = -1;
    var els = document.querySelectorAll("div, span, p, b, strong, em");
    var priceRe = /^(?:US\s*\${'$'}|\${'$'}|USD\s*|€|£)\s*([0-9]{1,5}(?:,[0-9]{3})*(?:\.[0-9]{1,2})?)${'$'}/i;
    for (var i = 0; i < els.length && i < 2500; i++) {
      var el = els[i];
      if (!el || el.children.length > 8) continue;
      if (el.closest && el.closest('header, nav, script, style, [class*="review"], [class*="recommend"], [class*="more-to-love"], [class*="similar"], [class*="coupon"], [class*="promo"]')) continue;
      var raw = String(el.textContent || "").replace(/[\u200E\u200F\u00A0]/g, " ").replace(/\s+/g, " ").replace(/\s*\.\s*/g, ".").replace(/(\${'$'}|€|£)\s+/g, "${'$'}1").trim();
      if (!raw || raw.length > 18) continue;
      var m = raw.match(priceRe);
      if (!m) continue;
      var p = parseFloat(m[1].replace(/,/g, ""));
      if (!(p > 0 && p < 100000)) continue;
      if (isStrikethrough(el)) continue;
      var ctx = String((el.parentElement && el.parentElement.textContent) || "").toLowerCase();
      if (/coupon|delay|refund|shipping|save\s*\${'$'}|\boff\b|\bcoins\b|\bper\s+month\b|\binstallment\b/.test(ctx) && raw.length < ctx.length && ctx.length < 90) {
        if (maxFontSize(el) < 18) continue;
      }
      var rect;
      try { rect = el.getBoundingClientRect(); } catch (e) { continue; }
      if (!rect || rect.width === 0 || rect.height === 0) continue;
      var fs = maxFontSize(el);
      var hasUsd = /\${'$'}|USD/i.test(raw) ? 1 : 0;
      var score = fs * 10 + hasUsd * 2 - (el.children.length * 0.5);
      if (score > bestScore) {
        bestScore = score;
        bestPrice = p;
      }
    }
    if (bestPrice > 0) return bestPrice;
    try {
      var bodyText = String((document.body && document.body.innerText) || "");
      var cut = bodyText.search(/\b(Reviews|Customer Reviews|More to love|Specifications|Item guides)\b/i);
      if (cut > 120) bodyText = bodyText.slice(0, cut);
      bodyText = bodyText.replace(/\s*\.\s*/g, ".").replace(/(\${'$'}|€|£)\s+/g, "${'$'}1");
      var re = /(?:US\s*\${'$'}|\${'$'}|USD\s*)([0-9]{1,5}(?:,[0-9]{3})*\.[0-9]{2})/gi;
      var mm;
      while ((mm = re.exec(bodyText)) !== null) {
        var around = bodyText.slice(Math.max(0, mm.index - 20), Math.min(bodyText.length, mm.index + 32)).toLowerCase();
        if (/coupon|delay|refund|save|shipping/.test(around)) continue;
        var val = parseFloat(mm[1].replace(/,/g, ""));
        if (val > 0 && val < 100000) return val;
      }
    } catch (e) {}
    return 0;
  }
  function getLdProduct() {
    var out = { product: null, breadcrumbs: [] };
    document.querySelectorAll('script[type="application/ld+json"]').forEach(function(sc) {
      try {
        var ld = JSON.parse(sc.textContent || "");
        var list = Array.isArray(ld) ? ld : (Array.isArray(ld["@graph"]) ? ld["@graph"] : [ld]);
        list.forEach(function(e) {
          if (!e || typeof e !== "object") return;
          var tp = String(e["@type"] || "");
          if (/Product/i.test(tp) && !out.product) out.product = e;
          if (/BreadcrumbList/i.test(tp) && Array.isArray(e.itemListElement)) {
            e.itemListElement.forEach(function(it) {
              var nm = clean(it.name || (it.item && it.item.name) || "");
              if (nm && !/^(home|all categories|aliexpress)${'$'}/i.test(nm) && out.breadcrumbs.indexOf(nm) < 0) out.breadcrumbs.push(nm);
            });
          }
        });
      } catch (x) {}
    });
    return out;
  }
  function promoteDescImages(html) {
    if (!html) return "";
    try {
      var box = document.createElement("div");
      box.innerHTML = html;
      box.querySelectorAll("img").forEach(function(im) {
        var u = im.getAttribute("data-src") || im.getAttribute("data-ks-lazyload") || im.getAttribute("data-lazy") || im.getAttribute("data-original") || im.getAttribute("src") || "";
        if ((!u || /^data:/i.test(u)) && im.getAttribute("srcset")) u = im.getAttribute("srcset").split(",")[0].trim().split(" ")[0];
        u = normImg(u);
        if (u) {
          im.setAttribute("src", u);
          im.removeAttribute("data-src");
        } else {
          im.remove();
        }
      });
      return stripJunk(box.innerHTML);
    } catch (e) {
      return html;
    }
  }
  function findSectionHeading(re) {
    var els = document.querySelectorAll("h1, h2, h3, h4, [class*='title'], [class*='header'], [id*='nav-']");
    for (var i = 0; i < els.length; i++) {
      var e = els[i];
      if (e.closest && e.closest('header, nav, [class*="review"], [class*="recommend"], [class*="more-to-love"]')) continue;
      if (e.children.length > 3) continue;
      if (re.test(clean(e.textContent))) return e;
    }
    return null;
  }
  function getDescHtml() {
    var roots = document.querySelectorAll('#product-description, [data-pl="product-description"], [class*="description--product-description"], [class*="description--origin-part"], [class*="detail-desc-decorate-richtext"], #nav-description, [class*="pdp-description"], [class*="desc--container"], [class*="detail-desc"]');
    var best = "";
    function consider(raw) {
      var h = promoteDescImages(stripJunk(raw));
      if (!h) return;
      if (/sku-item--|slider--item|image-view-magnifier|more-to-love|review--list/i.test(h)) return;
      var textLen = h.replace(/<[^>]+>/g, "").trim().length;
      if ((textLen > 20 || /<img\b/i.test(h)) && h.length > best.length) best = h;
    }
    function check(node) {
      if (!node) return;
      if (node.shadowRoot) consider(node.shadowRoot.innerHTML);
      if (node.tagName === "TEMPLATE" && node.content) {
        var tw = document.createElement("div");
        tw.appendChild(node.content.cloneNode(true));
        consider(tw.innerHTML);
      }
      if (node.tagName === "IFRAME") {
        try {
          if (node.contentDocument && node.contentDocument.body) consider(node.contentDocument.body.innerHTML);
        } catch (e) {}
      }
    }
    roots.forEach(function(root) {
      if (root.closest && root.closest('[class*="review"], [class*="recommend"], [class*="more-to-love"], [class*="sku-"], [class*="slider--"]')) return;
      check(root);
      if (root.querySelectorAll) root.querySelectorAll("*").forEach(check);
      if (!best) consider(root.innerHTML);
    });
    if (!best && window._d_c_ && window._d_c_.DCData && window._d_c_.DCData.detailDesc) {
      consider(String(window._d_c_.DCData.detailDesc));
    }
    return best;
  }
  var extraPopupSpecs = {};
  var popupOpened = false;
  function collectSpecsFromRoot(root, target) {
    if (!root || !root.querySelectorAll) return;
    function put(k, v) {
      k = clean(k).replace(/:${'$'}/, "");
      v = clean(v);
      if (k && v && k.length < 80 && v.length < 240 && !target[k] && !/^(customer reviews|choice|ships from|free shipping|high-concerned chemical)${'$'}/i.test(k)) {
        target[k] = v;
      }
    }
    root.querySelectorAll('[class*="specification--prop"], [class*="prop--item"], [class*="spec--item"], [class*="attribute--item"], [class*="detail--item"]').forEach(function(p) {
      var k = (p.querySelector('[class*="specification--title"], [class*="title"], [class*="name"], [class*="label"]') || {}).textContent;
      var v = (p.querySelector('[class*="specification--desc"], [class*="desc"], [class*="value"]') || {}).textContent;
      put(k, v);
    });
    root.querySelectorAll('table tr').forEach(function(tr) {
      var cells = tr.querySelectorAll("th, td");
      for (var i = 0; i + 1 < cells.length; i += 2) { put(cells[i].textContent, cells[i + 1].textContent); }
    });
    root.querySelectorAll('dl').forEach(function(dl) {
      var dts = dl.querySelectorAll("dt"), dds = dl.querySelectorAll("dd");
      for (var i = 0; i < dts.length && i < dds.length; i++) { put(dts[i].textContent, dds[i].textContent); }
    });
  }
  function harvestOpenPopups() {
    document.querySelectorAll('[role="dialog"], [class*="drawer"], [class*="popup"], [class*="sheet"], [class*="modal"]').forEach(function(box) {
      var heading = clean((box.querySelector('h1,h2,h3,h4,[class*="title"],[class*="header"]') || {}).textContent || "");
      if (/spec|detail|attribut|parameter|overview|characteristic/i.test(heading) || box.querySelector('[class*="specification"], [class*="prop--item"]')) {
        collectSpecsFromRoot(box, extraPopupSpecs);
        var closeBtn = box.querySelector('[aria-label*="close" i], [class*="close"], button[class*="close"]');
        if (closeBtn) { try { closeBtn.click(); } catch (e) {} }
      }
    });
  }
  function expandCollapsedSections() {
    try {
      var specEl = document.querySelector('#nav-specification, [data-pl="product-specs"], [class*="specification--wrap"], [class*="specification"]') || findSectionHeading(/^Specifications${'$'}/i);
      var descEl = document.querySelector('#nav-description, #product-description, [data-pl="product-description"], [class*="description--product-description"], [class*="description--origin-part"]') || findSectionHeading(/^(Description|Item description)${'$'}/i);
      var stopEl = findSectionHeading(/^(More to love|Store|Seller|Customer Reviews|Recommended)/i);
      document.querySelectorAll('button, a, [role="button"], [class*="extend--btn"], [class*="specification--btn"]').forEach(function(el) {
        var txt = clean(el.textContent || "");
        if (!/^(view more|show more|see more|view all|show all|see all|more specs|expand)${'$'}/i.test(txt)) return;
        if (el.closest && el.closest('header, nav, footer, [class*="review"], [class*="recommend"], [class*="more-to-love"], [class*="store-"]')) return;
        var inside = el.closest && el.closest('[class*="specification"], #nav-specification, [data-pl*="spec"], [class*="description--"], #nav-description, #product-description, [class*="extend--"]');
        var between = false;
        if (!inside && specEl && typeof specEl.compareDocumentPosition === "function") {
          var afterSpec = !!(specEl.compareDocumentPosition(el) & 4);
          var beforeStop = !stopEl || !!(el.compareDocumentPosition(stopEl) & 4);
          if (afterSpec && beforeStop) between = true;
        }
        if (!inside && !between && descEl && typeof descEl.compareDocumentPosition === "function") {
          var afterDesc = !!(descEl.compareDocumentPosition(el) & 4);
          var beforeStop2 = !stopEl || !!(el.compareDocumentPosition(stopEl) & 4);
          if (afterDesc && beforeStop2) between = true;
        }
        if (inside || between) {
          try { el.click(); } catch (e) {}
        }
      });
      if (!popupOpened) {
        var specRows = document.querySelectorAll('[class*="spec"] [class*="more"], [class*="attribute"] [class*="more"], [class*="product-prop"], [data-pl*="spec"] button, [class*="specifications"] button');
        for (var i = 0; i < specRows.length; i++) {
          var el = specRows[i];
          var t = clean(el.textContent || "");
          if (/spec|detail|item specifics|attribute|parameter|see all|view more/i.test(t) || el.matches('[class*="spec"] [class*="more"], [class*="attribute"] [class*="more"]')) {
            popupOpened = true;
            try { el.click(); } catch (e) {}
            setTimeout(harvestOpenPopups, 350);
            break;
          }
        }
      }
    } catch (e) {}
  }
  function capture() {
    var rp = getStructuredState();
    var ld = getLdProduct();
    var ldProd = ld.product || {};
    var idm = location.pathname.match(/\/(?:item|i)\/(\d{6,20})/);
    var itemId = idm ? idm[1] : String((rp.productInfoComponent && rp.productInfoComponent.id) || (rp.actionModule && rp.actionModule.productId) || (rp.commonModule && rp.commonModule.productId) || (rp.metaDataComponent && rp.metaDataComponent.productId) || "");

    var titleCandidates = [];
    if (rp.productInfoComponent && rp.productInfoComponent.subject) titleCandidates.push(rp.productInfoComponent.subject);
    if (rp.titleModule && rp.titleModule.subject) titleCandidates.push(rp.titleModule.subject);
    if (rp.subject) titleCandidates.push(rp.subject);
    if (ldProd.name) titleCandidates.push(ldProd.name);
    var titleSelectors = [
      '[data-pl="product-title"]',
      'h1[class*="title--line"]',
      '[class*="title--wrap"] h1',
      '[class*="pdp-title"]',
      '[class*="product-title-text"]',
      '[class*="product-title"]',
      '[class*="ItemTitle"]',
      '[data-testid*="title"]',
      '[class*="title--title"]',
      'h1'
    ];
    for (var ts = 0; ts < titleSelectors.length; ts++) {
      document.querySelectorAll(titleSelectors[ts]).forEach(function(el) {
        var txt = cleanTitle(el.textContent);
        if (txt && txt.length >= 6 && txt.length <= 280) titleCandidates.push(txt);
      });
    }
    var ogTitle = (document.querySelector('meta[property="og:title"]') || {}).content || "";
    var twTitle = (document.querySelector('meta[name="twitter:title"]') || {}).content || "";
    if (ogTitle) titleCandidates.push(ogTitle);
    if (twTitle) titleCandidates.push(twTitle);
    if (document.title) titleCandidates.push(document.title);
    var title = "";
    for (var ti = 0; ti < titleCandidates.length; ti++) {
      var cand = cleanTitle(titleCandidates[ti]);
      if (cand) { title = cand; break; }
    }

    var price = 0;
    var pComp = rp.priceComponent || rp.priceModule || null;
    if (pComp) {
      var dp = pComp.discountPrice || pComp.origPrice || pComp;
      if (dp && dp.minActivityAmount && dp.minActivityAmount.value) price = parseFloat(dp.minActivityAmount.value);
      else if (dp && dp.minAmount && dp.minAmount.value) price = parseFloat(dp.minAmount.value);
      else if (dp && dp.maxActivityAmount && dp.maxActivityAmount.value) price = parseFloat(dp.maxActivityAmount.value);
      else if (pComp.formatedActivityPrice) price = parseMoney(pComp.formatedActivityPrice);
      else if (pComp.formatedPrice) price = parseMoney(pComp.formatedPrice);
      else if (pComp.price) price = parseMoney(pComp.price);
    }
    if (!price && ldProd.offers) {
      var off = Array.isArray(ldProd.offers) ? ldProd.offers[0] : ldProd.offers;
      if (off) price = parseMoney(off.lowPrice || off.price || "");
    }
    if (!price) price = scanScriptPrice();
    if (!price) {
      var priceSelectors = [
        '[class*="price--currentPriceText"]',
        '[class*="product-price-current"]',
        '[data-pl="product-price"]',
        '[class*="price--current--"]',
        '[class*="es--wrap--"]',
        '[class*="price-default--current"]',
        '[class*="Price--current"]',
        '[class*="current-price"]',
        '[class*="pdp-price"]',
        '[class*="product-price"]',
        '[class*="price--wrap"]'
      ];
      for (var ps = 0; ps < priceSelectors.length && !price; ps++) {
        document.querySelectorAll(priceSelectors[ps]).forEach(function(el) {
          if (price) return;
          if (el.closest && el.closest('[class*="review"], [class*="recommend"], [class*="more-to-love"], [class*="similar"]')) return;
          if (isStrikethrough(el)) return;
          var p = parseMoney(el.textContent);
          if (p > 0 && p < 100000) price = p;
        });
      }
    }
    if (!price) {
      var ogPrice = (document.querySelector('meta[property="product:price:amount"], meta[property="og:price:amount"], meta[name="twitter:data1"]') || {}).content;
      if (ogPrice) price = parseMoney(ogPrice);
    }
    if (!price) price = scanVisualPrice();

    var images = [], seen = {}, seenKf = {};
    function addImg(u, im) {
      if (im) {
        if (im.closest && im.closest('[class*="video"], [class*="play"], [data-role*="video"], [class*="review"], [class*="recommend"], [class*="more-to-love"], [class*="avatar"], [class*="flag"]')) return;
        if (im.naturalWidth > 0 && im.naturalWidth < 120 && im.naturalHeight > 0 && im.naturalHeight < 120) return;
      }
      u = normImg(u);
      if (!u || seen[u] || /video|play[-_]?btn|play[-_]?icon|triangle|icon|sprite|logo|avatar|spacer|pixel|20x20|48x48|64x64|96x96|badge|coupon/i.test(u)) return;
      var km = u.match(/\/kf\/([A-Za-z0-9]+)/i);
      if (km) {
        var kf = km[1].toLowerCase();
        if (seenKf[kf]) return;
        seenKf[kf] = 1;
      }
      seen[u] = 1;
      images.push(u);
    }
    if (rp.imageComponent && Array.isArray(rp.imageComponent.imagePathList)) {
      rp.imageComponent.imagePathList.forEach(function(u) { addImg(u, null); });
    }
    if (rp.imageModule && Array.isArray(rp.imageModule.imagePathList)) {
      rp.imageModule.imagePathList.forEach(function(u) { addImg(u, null); });
    }
    if (Array.isArray(rp.imagePathList)) {
      rp.imagePathList.forEach(function(u) { addImg(u, null); });
    }
    if (window._d_c_ && window._d_c_.DCData && Array.isArray(window._d_c_.DCData.imagePathList)) {
      window._d_c_.DCData.imagePathList.forEach(function(u) { addImg(u, null); });
    }
    if (ldProd.image) {
      (Array.isArray(ldProd.image) ? ldProd.image : [ldProd.image]).forEach(function(u) { addImg(u, null); });
    }
    document.querySelectorAll('[class*="slider--img"] img, [class*="slider--item"] img, [class*="image-view-magnifier"] img, [class*="image-slider"] img, [class*="gallery"] img, [class*="swiper"] img, [class*="carousel"] img, [class*="banner"] img, img[src*="alicdn.com/kf/"], img[src*="aliexpress-media.com/kf/"]').forEach(function(im) {
      var u = im.currentSrc || im.src || im.getAttribute("data-src") || im.getAttribute("data-lazy") || "";
      if (!u && im.getAttribute("srcset")) u = im.getAttribute("srcset").split(",")[0].trim().split(" ")[0];
      if (!/alicdn\.com\/kf\/|aliexpress-media\.com\/kf\//i.test(u) && (!im.closest || !im.closest('[class*="slider"], [class*="gallery"], [class*="swiper"], [class*="carousel"], [class*="banner"]'))) return;
      addImg(u, im);
    });
    var ogImg = (document.querySelector('meta[property="og:image"]') || {}).content;
    if (ogImg) addImg(ogImg, null);

    var specs = Object.assign({}, extraPopupSpecs);
    function addSpec(k, v) {
      k = clean(k).replace(/:${'$'}/, "");
      v = clean(v);
      if (k && v && k.length < 80 && v.length < 240 && !specs[k] && !/^(customer reviews|choice|ships from|free shipping|high-concerned chemical)${'$'}/i.test(k)) specs[k] = v;
    }
    var propList = (rp.productPropComponent && Array.isArray(rp.productPropComponent.props)) ? rp.productPropComponent.props : ((rp.specsModule && Array.isArray(rp.specsModule.props)) ? rp.specsModule.props : (Array.isArray(rp.props) ? rp.props : []));
    propList.forEach(function(p) { addSpec(p.attrName || p.name, p.attrValue || p.value); });
    document.querySelectorAll('[class*="specification--prop"], [class*="prop--item"], [class*="spec--item"]').forEach(function(p) {
      var k = (p.querySelector('[class*="specification--title"], [class*="title"], [class*="name"], [class*="label"]') || {}).textContent;
      var v = (p.querySelector('[class*="specification--desc"], [class*="desc"], [class*="value"]') || {}).textContent;
      addSpec(k, v);
    });
    document.querySelectorAll('[class*="specification"] table tr, #nav-specification table tr, [class*="spec"] table tr').forEach(function(tr) {
      var cells = tr.querySelectorAll("th, td");
      for (var i = 0; i + 1 < cells.length; i += 2) { addSpec(cells[i].textContent, cells[i + 1].textContent); }
    });

    var cat = [];
    if (rp.breadcrumbComponent && Array.isArray(rp.breadcrumbComponent.pathList)) {
      rp.breadcrumbComponent.pathList.forEach(function(it) {
        var nm = clean(it.name);
        if (nm && !/^(home|all categories|aliexpress)${'$'}/i.test(nm) && cat.indexOf(nm) < 0) cat.push(nm);
      });
    }
    if (!cat.length) {
      document.querySelectorAll('[class*="breadcrumb"] a, nav[aria-label*="breadcrumb"] a').forEach(function(a) {
        var t = clean(a.textContent);
        if (t && !/^(home|all categories|aliexpress)${'$'}/i.test(t) && cat.indexOf(t) < 0) cat.push(t);
      });
    }
    if (!cat.length && ld.breadcrumbs.length) cat = ld.breadcrumbs.slice();

    var store = clean((rp.sellerComponent && rp.sellerComponent.storeName) || (rp.storeModule && rp.storeModule.storeName) || (document.querySelector('[class*="store-detail--storeName"], [class*="store-info--name"], [class*="storeName"]') || {}).textContent || "");
    var brand = specs["Brand Name"] || specs["Brand"] || (ldProd.brand && (ldProd.brand.name || ldProd.brand)) || "";
    brand = clean(brand);
    if (!brand && store) {
      var bm = store.match(/^([A-Za-z0-9][A-Za-z0-9&\- ]{1,24}?)\s+(?:Official\s+)?Store${'$'}/i);
      if (bm) brand = bm[1];
    }
    if (!brand && title) {
      var tm = title.match(/^([A-Z][A-Z0-9\-]{2,18})\s+/);
      if (tm && !/^(NEW|HOT|USB|LED|LCD|DIY|OEM|PRO|MAX|MINI|FAST|FREE|MEN|WOMEN|KIDS)${'$'}/.test(tm[1])) brand = tm[1];
    }

    var attrs = {}, items = [], selected = {};
    var skuComp = rp.skuComponent || rp.skuModule || rp;
    var props = skuComp.productSKUPropertyList || [];
    var skuPrices = (rp.priceComponent && rp.priceComponent.skuPriceList) ? rp.priceComponent.skuPriceList : ((rp.priceModule && rp.priceModule.skuPriceList) ? rp.priceModule.skuPriceList : (skuComp.skuPriceList || []));
    if (props.length && skuPrices.length) {
      var valMap = {}, imgMap = {};
      props.forEach(function(prop) {
        var label = clean(prop.skuPropertyName || "Option");
        var vals = [];
        (prop.skuPropertyValues || []).forEach(function(pv) {
          var vid = String(pv.propertyValueId || "");
          var nm = clean(pv.propertyValueDisplayName || pv.propertyValueName || "");
          if (!vid || !nm) return;
          if (vals.indexOf(nm) < 0) vals.push(nm);
          valMap[vid] = { label: label, name: nm };
          if (pv.skuPropertyImagePath) imgMap[vid] = normImg(pv.skuPropertyImagePath);
        });
        if (vals.length) attrs[label] = vals;
      });
      skuPrices.forEach(function(row) {
        var ids = String(row.skuPropIds || "").split(",").filter(Boolean);
        var a = {}, im = "", il = "";
        ids.forEach(function(pid) {
          if (valMap[pid]) a[valMap[pid].label] = valMap[pid].name;
          if (imgMap[pid] && !im) { im = imgMap[pid]; il = valMap[pid] ? valMap[pid].name : ""; }
        });
        if (!Object.keys(a).length) return;
        var vo = row.skuVal || {};
        var p = parseFloat((vo.skuActivityAmount && vo.skuActivityAmount.value) || (vo.skuAmount && vo.skuAmount.value) || price || 0);
        var qty = typeof vo.availQuantity === "number" ? vo.availQuantity : null;
        items.push({
          id: String(row.skuIdStr || row.skuId || ids.join("-")),
          price: p > 0 ? p : price,
          in_stock: qty === null ? true : qty > 0,
          stock: qty,
          attrs: a,
          image: im || images[0] || "",
          image_label: il
        });
      });
    } else {
      var pics = {};
      document.querySelectorAll('[class*="sku-item--property"], [class*="sku--property"], [class*="sku-property"]').forEach(function(g) {
        var raw = clean((g.querySelector('[class*="sku-item--title"], [class*="sku--title"], [class*="property-title"]') || {}).textContent || "");
        var parts = raw.split(":");
        var label = clean(parts[0]);
        if (!label) return;
        if (parts[1]) selected[label] = clean(parts.slice(1).join(":"));
        var vals = [];
        g.querySelectorAll('[class*="sku-item--image"], [class*="sku-item--text"], [class*="sku--image"], [class*="sku--text"]').forEach(function(el) {
          var im = el.querySelector("img");
          var val = im ? clean(im.alt || el.title || el.textContent) : clean(el.textContent);
          if (!val) return;
          if (vals.indexOf(val) < 0) vals.push(val);
          if (im) {
            pics[label] = pics[label] || {};
            pics[label][val] = normImg(im.currentSrc || im.src || im.getAttribute("data-src"));
          }
        });
        if (vals.length) attrs[label] = vals;
      });
      var keys = Object.keys(attrs);
      if (keys.length) {
        var combos = [{}];
        keys.forEach(function(k) {
          var next = [];
          combos.forEach(function(c) {
            attrs[k].forEach(function(v) {
              if (next.length < 60) {
                var n = Object.assign({}, c);
                n[k] = v;
                next.push(n);
              }
            });
          });
          combos = next;
        });
        items = combos.map(function(c, i) {
          var im = "", lab = "";
          Object.keys(c).some(function(k) {
            if (pics[k] && pics[k][c[k]]) { im = pics[k][c[k]]; lab = c[k]; return true; }
            return false;
          });
          return { id: "dom-" + (i + 1), price: price, in_stock: true, attrs: c, image: im, image_label: lab };
        });
      }
    }

    return {
      source: "aliexpress",
      item_id: itemId,
      url: location.href,
      title: title,
      price: price,
      in_stock: true,
      brand: brand,
      category: cat.slice(0, 4),
      store_name: store,
      images: images.slice(0, 20),
      specifics: specs,
      description_html: getDescHtml(),
      variations: { attributes: attrs, items: items, selected: selected }
    };
  }
  function merge(a, b) {
    var imgs = [], s = {};
    (a.images || []).concat(b.images || []).forEach(function(u) { if (u && !s[u]) { s[u] = 1; imgs.push(u); } });
    var specs = Object.assign({}, a.specifics || {}, b.specifics || {}, extraPopupSpecs);
    var desc = ((b.description_html || "").length >= (a.description_html || "").length) ? b.description_html : a.description_html;
    var vars = ((b.variations && b.variations.items && b.variations.items.length) >= (a.variations && a.variations.items && a.variations.items.length)) ? b.variations : a.variations;
    return {
      source: "aliexpress",
      item_id: a.item_id || b.item_id || "",
      url: b.url || a.url || location.href,
      title: a.title || b.title || "",
      price: (a.price > 0 ? a.price : b.price) || 0,
      in_stock: true,
      brand: a.brand || b.brand || "",
      category: (a.category && a.category.length) ? a.category : (b.category || []),
      store_name: a.store_name || b.store_name || "",
      images: imgs.slice(0, 20),
      specifics: specs,
      description_html: desc || "",
      variations: vars || { attributes: {}, items: [], selected: {} }
    };
  }
  function slimHtml(payload) {
    var dw = payload.description_html ? ('<div class="wcalx-shadow-desc">' + payload.description_html + '</div>') : '';
    var safeJson = JSON.stringify(payload).replace(/<\//g, "<\\/");
    return '<!doctype html><html><head><script id="wcalx-captured" type="application/json">' + safeJson + '</script></head><body>' + dw + '</body></html>';
  }
  var initial = capture();
  var sc = document.scrollingElement || document.documentElement || document.body;
  var h = Math.max(sc ? sc.scrollHeight : 0, 3200);
  var origY = window.scrollY || (sc ? sc.scrollTop : 0) || 0;
  try { window.scrollTo(0, h * 0.35); } catch (e) {}
  setTimeout(function() {
    expandCollapsedSections();
    var s1 = capture();
    h = Math.max(sc ? sc.scrollHeight : 0, h);
    try { window.scrollTo(0, h * 0.65); } catch (e) {}
    setTimeout(function() {
      expandCollapsedSections();
      var s2 = capture();
      h = Math.max(sc ? sc.scrollHeight : 0, h);
      try { window.scrollTo(0, h * 0.9); } catch (e) {}
      setTimeout(function() {
        expandCollapsedSections();
        harvestOpenPopups();
        var s3 = capture();
        try { window.scrollTo(0, origY); } catch (e) {}
        setTimeout(function() {
          harvestOpenPopups();
          var finalSnap = capture();
          var merged = merge(merge(initial, s1), merge(merge(s2, s3), finalSnap));
          finish(merged, slimHtml(merged));
        }, 450);
      }, 650);
    }, 650);
  }, 600);
})();
""".trimIndent()
}
