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
  function findVideo(isAmazon) {
    var url = "", poster = "";
    function cleanU(u) {
      return String(u || "").trim()
        .replace(/\\\//g, "/").replace(/\\u002[fF]/g, "/")
        .replace(/\\u0026/gi, "&").replace(/&amp;/g, "&")
        .replace(/\\+${'$'}/, "");
    }
    function okV(u) {
      u = cleanU(u); if (!u) return ""; if (u.indexOf("//") === 0) u = "https:" + u;
      u = u.replace(/#.*${'$'}/, "");
      if (!/^https:\/\//i.test(u) || /\.m3u8(?:\?|${'$'})|\.(?:vtt|srt|ttml)(?:\?|${'$'})|closed[-_]captions|\/al-na-/i.test(u)) return "";
      return /^https:\/\/(?:[a-z0-9.-]*(?:aliexpress-media|alicdn|taobao|alibaba|aliexpress|media-amazon|ssl-images-amazon|amazon)\.com|[a-z0-9.-]*cloudfront\.net)\//i.test(u) ? u : "";
    }
    function okP(u) {
      u = cleanU(u); if (!u) return ""; if (u.indexOf("//") === 0) u = "https:" + u;
      return /^https:\/\/[a-z0-9.-]*(aliexpress-media|alicdn|media-amazon|ssl-images-amazon|images-amazon)\.com\//i.test(u) ? u : "";
    }
    function scoreAmz(u) {
      var s = 0;
      if (/vse-vms-transcoding-artifact/i.test(u)) s += 100;
      else if (/aplus-media/i.test(u)) s += 40;
      if (/\b1080\b|1080p/i.test(u)) s += 30;
      else if (/\b720\b|720p/i.test(u)) s += 20;
      else if (/\b480\b|480p/i.test(u)) s += 10;
      return s;
    }
    function alxFromText(norm) {
      var m = norm.match(/https?:\/\/(?:[a-z0-9.-]*(?:aliexpress-media|alicdn|taobao|alibaba|aliexpress)\.com)\/[^"'\s<>)\\]+\.mp4(?:\?[^"'\s<>)\\]*)?/i);
      if (m) {
        var cAlx = okV(m[0]);
        if (cAlx) {
          var pmA = norm.match(/"(?:coverUrl|posterUrl|videoCover|imageUrl)"\s*:\s*"(https?:[^"]+)"/i);
          return { u: cAlx, p: pmA ? okP(pmA[1]) : "" };
        }
      }
      var idM = norm.match(/"videoId"\s*:\s*"?(\d{6,20})"?/i);
      var uidM = norm.match(/"(?:videoUid|memberSeq|sellerAdminSeq|sellerId)"\s*:\s*"?(\d{5,20})"?/i);
      if (idM && uidM) {
        var synth = "https://video.aliexpress-media.com/play/u/ae_sg_item/" + uidM[1] + "/p/1/e/6/t/10301/" + idM[1] + ".mp4";
        var pmS = norm.match(/"(?:coverUrl|posterUrl|videoCover|imageUrl)"\s*:\s*"(https?:[^"]+)"/i);
        return { u: synth, p: pmS ? okP(pmS[1]) : "" };
      }
      return null;
    }
    document.querySelectorAll("video").forEach(function(v) {
      if (url) return;
      var s = okV(v.currentSrc || v.getAttribute("src") || "");
      if (!s) { var sr = v.querySelector("source[src]"); if (sr) s = okV(sr.getAttribute("src") || ""); }
      if (s) { url = s; poster = okP(v.getAttribute("poster") || ""); }
    });
    if (!url) {
      var attrNodes = document.querySelectorAll("[data-video-url],[data-vse-video-url],[data-media-url],[data-src*='.mp4'],a[href*='.mp4']");
      for (var ai = 0; ai < attrNodes.length && !url; ai++) {
        var el = attrNodes[ai];
        var candA = okV(el.getAttribute("data-video-url") || el.getAttribute("data-vse-video-url") || el.getAttribute("data-media-url") || el.getAttribute("data-src") || el.getAttribute("href") || "");
        if (candA) {
          url = candA;
          var imA = el.querySelector("img");
          poster = okP(el.getAttribute("data-poster") || el.getAttribute("data-slate-url") || (imA ? (imA.currentSrc || imA.src) : "") || "");
        }
      }
    }
    if (!url) {
      var best = "", bestScore = -1, bestPoster = "";
      var scripts = document.querySelectorAll("script");
      for (var i = 0; i < scripts.length; i++) {
        var raw = scripts[i].textContent || "";
        if (!raw || (!/mp4/i.test(raw) && !/videoId/i.test(raw))) continue;
        var norm = raw.replace(/\\\//g, "/").replace(/\\u002[fF]/g, "/").replace(/\\u0026/gi, "&").replace(/\\"/g, '"');
        if (isAmazon) {
          var matches = norm.match(/https?:\/\/(?:[a-z0-9.-]*media-amazon\.com|[a-z0-9.-]*cloudfront\.net)\/[^"'\s<>)\\]+\.mp4(?:\?[^"'\s<>)\\]*)?/gi) || [];
          for (var mi = 0; mi < matches.length; mi++) {
            var cand = okV(matches[mi]); if (!cand) continue;
            var sc = scoreAmz(cand);
            if (/videoBlock|ImageBlockATF|"videos"|"isVideo":true/i.test(norm)) sc += 50;
            if (sc > bestScore) {
              bestScore = sc; best = cand;
              var pm = norm.match(/"(?:slateUrl|videoThumbnail|thumbUrl|posterUrl|videoPoster|hiRes|large)"\s*:\s*"(https?:[^"]+\.(?:jpg|jpeg|png|webp)[^"]*)"/i);
              if (pm) bestPoster = okP(pm[1]);
            }
          }
        } else {
          var found = alxFromText(norm);
          if (found && found.u) { best = found.u; bestPoster = found.p; break; }
        }
      }
      if (best) { url = best; if (!poster) poster = bestPoster; }
    }
    if (!url && !isAmazon) {
      try {
        var rps = [window.runParams, window._init_data_, window.__AER_DATA__, window._dida_config_];
        for (var j = 0; j < rps.length && !url; j++) {
          var o = rps[j]; if (!o) continue;
          var rawR = JSON.stringify(o).replace(/\\\//g, "/").replace(/\\u002[fF]/g, "/").replace(/\\u0026/gi, "&");
          var f2 = alxFromText(rawR);
          if (f2 && f2.u) { url = f2.u; if (!poster) poster = f2.p; }
        }
      } catch (e) {}
    }
    return { video_url: url, video_poster: poster };
  }

  /* ---------------- Amazon capture (exact v1.11.0 desktop flow + video tag) ---------------- */
  if (isAmz) {
    function amzSlim(vid) {
      var d = document.documentElement.cloneNode(true);
      d.querySelectorAll("script").forEach(function(s) {
        if (!/colorImages|dimensionValuesDisplayData|variationValues|parentAsin|imageBlock|twister|mobile-landing-image-data|vse-vms|slateUrl|productVideos|"videos"/i.test(s.textContent || "")) s.remove();
      });
      d.querySelectorAll("style,svg,noscript,iframe,link,video,canvas").forEach(function(n) { n.remove(); });
      if (vid && vid.video_url) {
        var vt = document.createElement("script");
        vt.id = "wcalx-video";
        vt.type = "application/json";
        vt.textContent = JSON.stringify(vid).replace(/<\//g, "<\\/");
        (d.querySelector("head") || d).appendChild(vt);
      }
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
          var vid = findVideo(true);
          finishRaw({ source: "amazon", url: location.href, html: amzSlim(vid) });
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
  function extractRootHtml(root) {
    if (!root) return "";
    try {
      var isMobileDesc = (root.id === "detail_top_desc") || (root.getAttribute && root.getAttribute("data-exp-type") === "Itemdescription_exposure");
      if (!isMobileDesc) return root.innerHTML || "";
      var clone = root.cloneNode(true);
      clone.querySelectorAll('h3, [class*="title--"], [data-exp-type="new_specifications_exposure"], [class*="mask--"], [class*="report--"]').forEach(function(n) { n.remove(); });
      clone.querySelectorAll('[style]').forEach(function(el) {
        if (el.style) {
          el.style.height = "";
          el.style.maxHeight = "";
          el.style.overflow = "";
        }
      });
      return clone.innerHTML || "";
    } catch (e) {
      return root.innerHTML || "";
    }
  }
  function getDescHtml() {
    var roots = document.querySelectorAll('#detail_top_desc, [data-exp-type="Itemdescription_exposure"], #product-description, [data-pl="product-description"], [class*="description--product-description"], [class*="description--origin-part"], [class*="detail-desc-decorate-richtext"], #nav-description, [class*="pdp-description"], [class*="desc--container"], [class*="detail-desc"]');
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
      var prevBest = best;
      check(root);
      if (root.querySelectorAll) root.querySelectorAll("*").forEach(check);
      var extracted = extractRootHtml(root);
      if (extracted) consider(extracted);
      if (best === prevBest && root.innerHTML) consider(root.innerHTML);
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
    root.querySelectorAll('ul[class*="list--"] li, [data-exp-type*="specification"] li, li[class*="item--"]').forEach(function(li) {
      var spans = li.querySelectorAll("span");
      if (spans && spans.length >= 2) {
        put(spans[0].textContent, spans[1].textContent);
      }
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
      var hasMobileSpecs = !!box.querySelector('[data-exp-type*="specification"], ul[class*="list--"] li, li[class*="item--"]');
      if (/spec|detail|attribut|parameter|overview|characteristic/i.test(heading) || box.querySelector('[class*="specification"], [class*="prop--item"]') || hasMobileSpecs) {
        collectSpecsFromRoot(box, extraPopupSpecs);
        var closeBtn = box.querySelector('[aria-label*="close" i], [class*="closeBtn"], [class*="close--"], [class*="close"], button[class*="close"]');
        if (closeBtn) { try { closeBtn.click(); } catch (e) {} }
      }
    });
  }
  function expandCollapsedSections() {
    try {
      var viewAllDescBtn = document.querySelector('[data-ae-button-type="Itemdescription_click"]');
      if (viewAllDescBtn) {
        try { viewAllDescBtn.click(); } catch (e) {}
      }
      var specEl = document.querySelector('[data-exp-type="new_specifications_exposure"], #nav-specification, [data-pl="product-specs"], [class*="specification--wrap"], [class*="specification"]') || findSectionHeading(/^Specifications${'$'}/i);
      var descEl = document.querySelector('#detail_top_desc, [data-exp-type="Itemdescription_exposure"], #nav-description, #product-description, [data-pl="product-description"], [class*="description--product-description"], [class*="description--origin-part"]') || findSectionHeading(/^(Description|Item description)${'$'}/i);
      var stopEl = findSectionHeading(/^(More to love|Store|Seller|Customer Reviews|Recommended)/i);
      document.querySelectorAll('button, a, [role="button"], [class*="extend--btn"], [class*="specification--btn"]').forEach(function(el) {
        var txt = clean(el.textContent || "");
        if (!/^(view more|show more|see more|view all|show all|see all|more specs|expand)${'$'}/i.test(txt)) return;
        if (el.closest && el.closest('header, nav, footer, [class*="review"], [class*="recommend"], [class*="more-to-love"], [class*="store-"]')) return;
        var inside = el.closest && el.closest('[data-exp-type*="specification"], [data-exp-type="Itemdescription_exposure"], #detail_top_desc, [class*="specification"], #nav-specification, [data-pl*="spec"], [class*="description--"], #nav-description, #product-description, [class*="extend--"]');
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
        var mobileSpecBtn = document.querySelector('[data-ae-button-type="new_specifications_viewmore_click"]') || document.querySelector('[data-exp-type="new_specifications_exposure"] [class*="header--"]');
        if (mobileSpecBtn) {
          popupOpened = true;
          try { mobileSpecBtn.click(); } catch (e) {}
          setTimeout(harvestOpenPopups, 450);
          setTimeout(harvestOpenPopups, 950);
        }
      }
      if (!popupOpened) {
        var specRows = document.querySelectorAll('[class*="spec"] [class*="more"], [class*="attribute"] [class*="more"], [class*="product-prop"], [data-pl*="spec"] button, [class*="specifications"] button');
        for (var i = 0; i < specRows.length; i++) {
          var el = specRows[i];
          var t = clean(el.textContent || "");
          if (/spec|detail|item specifics|attribute|parameter|see all|view more/i.test(t) || el.matches('[class*="spec"] [class*="more"], [class*="attribute"] [class*="more"]')) {
            popupOpened = true;
            try { el.click(); } catch (e) {}
            setTimeout(harvestOpenPopups, 400);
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
      '[class*="titleText--"]',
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
        '[class*="priceWrap--"] [class*="current--"]',
        '[class*="priceWrap--"]',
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
    document.querySelectorAll('[data-exp-type*="specification"], [class*="specification"], #nav-specification').forEach(function(specRoot) {
      collectSpecsFromRoot(specRoot, specs);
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

    var store = clean((rp.sellerComponent && rp.sellerComponent.storeName) || (rp.storeModule && rp.storeModule.storeName) || (document.querySelector('[class*="store-detail--storeName"], [class*="store-info--name"], [class*="storeName"], a[href*="showcredential.htm"]') || {}).textContent || "");
    var descHtml = getDescHtml();
    var cleanBrand = function(raw) {
      var n = clean(String(raw || "").replace(/\s+(?:choice|plus)${'$'}/i, ""));
      if (!n || n.length < 2 || n.length > 50) return "";
      if (/^(?:sold\s+by\b|shop\s*\d+|store\s*\d+|seller\b)/i.test(n)) return "";
      if (/\b(?:sold\s+by|official\s+store|factory\s+store|global\s+store|flagship\s+store|store|shop|outlet|mall|seller|trading|wholesale|dropship|supplier|aliexpress|amazon)\b/i.test(n)) return "";
      if (/^(?:none|n\/a|na|other|others|no\s*brand|unbranded|generic|unknown|oem|odm|not\s+applicable|does\s*n.?t\s+apply|no\s+name|null|brand)${'$'}/i.test(n)) return "";
      if (/\bshop\d{4,}/i.test(n) || /^\d+${'$'}/.test(n)) return "";
      return n;
    };
    var brand = cleanBrand(specs["Brand Name"] || specs["Brand"] || (ldProd.brand && (ldProd.brand.name || ldProd.brand)) || "");
    if (!brand && descHtml) {
      var dTxt = descHtml.replace(/<(?:br|\/p|\/div|\/li|\/tr|\/h\d|td|th)[^>]*>/gi, "|").replace(/<[^>]+>/g, " ").replace(/&nbsp;/gi, " ");
      var dm = dTxt.match(/(?:^|[|;\n\r\u2022])\s*brand(?:\s*name)?\s*[:\-]\s*([^|;\n\r\u2022,]{2,40})/i);
      if (dm) brand = cleanBrand(dm[1]);
    }
    if (!brand && title) {
      var tm = title.match(/^([A-Z][A-Z0-9\-]{2,18})\s+/);
      if (tm && !/^(NEW|HOT|USB|LED|LCD|DIY|OEM|PRO|MAX|MINI|FAST|FREE|MEN|WOMEN|KIDS|BEST|TOP|ORIGINAL|HIGH|SUPER)${'$'}/.test(tm[1])) brand = cleanBrand(tm[1]);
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
      document.querySelectorAll('[class*="sku-item--property"], [class*="sku--property"], [class*="sku-property"], [class*="property--"]').forEach(function(g) {
        var swatches = g.querySelectorAll('[class*="sku-item--image"], [class*="sku-item--text"], [class*="sku--image"], [class*="sku--text"], [data-sku-col], [class*="skus--"] > div');
        if (!swatches || !swatches.length) return;
        var titleNode = g.querySelector('[class*="sku-item--title"], [class*="sku--title"], [class*="property-title"], [class*="title--"]');
        var skuValNode = g.querySelector('[class*="skuValue--"]');
        var rawTitle = clean((titleNode || {}).textContent || "");
        var skuValTxt = clean((skuValNode || {}).textContent || "").replace(/^:\s*/, "");
        var label = "";
        if (rawTitle) {
          label = clean(rawTitle.split(":")[0]);
        }
        if (!label) {
          var ind = clean((document.querySelector('[class*="indicatorLabelActive--"]') || {}).textContent || "");
          if (ind && ind.indexOf(":") > 0) label = clean(ind.split(":")[0]);
        }
        if (!label) label = "Option";
        if (skuValTxt) {
          selected[label] = skuValTxt;
        } else if (rawTitle.indexOf(":") > 0) {
          selected[label] = clean(rawTitle.split(":").slice(1).join(":"));
        }
        var vals = [];
        swatches.forEach(function(el, idx) {
          var im = el.querySelector("img");
          var val = im ? clean(im.alt || el.getAttribute("aria-label") || el.title || el.textContent) : clean(el.textContent || el.getAttribute("aria-label") || el.title);
          if (!val && el.className && /selected--/i.test(String(el.className)) && selected[label]) {
            val = selected[label];
          }
          if (!val) val = "Option " + (idx + 1);
          if (vals.indexOf(val) < 0) vals.push(val);
          if (im) {
            pics[label] = pics[label] || {};
            var srcUrl = normImg(im.currentSrc || im.src || im.getAttribute("data-src"));
            if (srcUrl) pics[label][val] = srcUrl;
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

    var vid = findVideo(false);
    if (vid.video_url && (!descHtml || descHtml.indexOf(vid.video_url) < 0)) {
      descHtml = (descHtml ? descHtml + "\n\n" : "") + '<p class="wipm-source-video">Product Video: ' + vid.video_url + '</p>';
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
      description_html: descHtml,
      video_url: vid.video_url,
      video_poster: vid.video_poster,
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
      video_url: a.video_url || b.video_url || "",
      video_poster: a.video_poster || b.video_poster || "",
      variations: vars || { attributes: {}, items: [], selected: {} }
    };
  }
  function slimHtml(payload) {
    var dw = payload.description_html ? ('<div class="wcalx-shadow-desc">' + payload.description_html + '</div>') : '';
    var safeJson = JSON.stringify(payload).replace(/<\//g, "<\\/");
    return '<!doctype html><html><head><script id="wcalx-captured" type="application/json">' + safeJson + '</script></head><body>' + dw + '</body></html>';
  }
  function readLiveMobilePrice() {
    var els = document.querySelectorAll('[class*="priceWrap--"] [class*="current--"], [class*="price--currentPriceText"], [class*="price--current--"]');
    for (var i = 0; i < els.length; i++) {
      if (isStrikethrough(els[i])) continue;
      var p = parseMoney(els[i].textContent);
      if (p > 0 && p < 100000) return p;
    }
    return 0;
  }
  function scanMobileSwatches(basePayload, done) {
    try {
      var groups = [];
      document.querySelectorAll('[class*="property--"]').forEach(function(g) {
        var sw = g.querySelectorAll('[data-sku-col]');
        if (!sw || !sw.length) sw = g.querySelectorAll('[class*="skus--"] > div');
        if (sw && sw.length) groups.push({ el: g, swatches: Array.prototype.slice.call(sw, 0, 30) });
      });
      if (!groups.length) { done(null); return; }
      groups = groups.slice(0, 3);
      var scanned = [];
      var gi = 0, si = 0;
      var origSelected = groups.map(function(gr) {
        return gr.el.querySelector('[class*="selected--"]');
      });
      function getGroupLabel(gr) {
        var titleNode = gr.el.querySelector('[class*="title--"]');
        var raw = clean((titleNode || {}).textContent || "");
        if (raw) {
          var lb = clean(raw.split(":")[0]);
          if (lb) return lb;
        }
        var ind = clean((document.querySelector('[class*="indicatorLabelActive--"]') || {}).textContent || "");
        if (ind && ind.indexOf(":") > 0) return clean(ind.split(":")[0]);
        return "Option";
      }
      function getActiveValue(gr, el, idx) {
        var sv = gr.el.querySelector('[class*="skuValue--"]');
        var name = clean((sv || {}).textContent || "").replace(/^:\s*/, "");
        if (!name) {
          var ind = clean((document.querySelector('[class*="indicatorLabelActive--"]') || {}).textContent || "");
          if (ind && ind.indexOf(":") > 0) name = clean(ind.split(":").slice(1).join(":"));
        }
        if (!name) {
          var im = el.querySelector("img");
          name = clean((im && im.alt) || el.getAttribute("aria-label") || el.title || el.textContent || "");
        }
        if (!name) name = "Option " + (idx + 1);
        return name;
      }
      function finalize() {
        origSelected.forEach(function(orig) {
          if (orig) { try { orig.click(); } catch (e) {} }
        });
        var attrs = {}, selected = {}, items = [];
        scanned.forEach(function(gData) {
          var vals = [];
          gData.entries.forEach(function(ent) {
            if (vals.indexOf(ent.name) < 0) vals.push(ent.name);
          });
          if (vals.length) {
            attrs[gData.label] = vals;
            if (gData.origName) selected[gData.label] = gData.origName;
          }
        });
        if (!Object.keys(attrs).length) { done(null); return; }
        var basePrice = (basePayload && basePayload.price) || 0;
        var baseImg = (basePayload && basePayload.images && basePayload.images[0]) || "";
        if (scanned.length === 1) {
          scanned[0].entries.forEach(function(ent, idx) {
            var a = {};
            a[scanned[0].label] = ent.name;
            items.push({
              id: ent.id || ("mob-" + (idx + 1)),
              price: ent.price > 0 ? ent.price : basePrice,
              in_stock: true,
              attrs: a,
              image: ent.image || baseImg,
              image_label: ent.name
            });
          });
        } else {
          var combos = [{}];
          scanned.forEach(function(gData) {
            var next = [];
            combos.forEach(function(c) {
              gData.entries.forEach(function(ent) {
                if (next.length < 60) {
                  var n = Object.assign({}, c);
                  n[gData.label] = ent.name;
                  next.push({ attrs: n, image: (c.__img || ent.image || ""), lab: (c.__lab || (ent.image ? ent.name : "")), price: ent.price || c.__price || basePrice });
                }
              });
            });
            combos = next.map(function(row) {
              var out = Object.assign({}, row.attrs);
              if (row.image) out.__img = row.image;
              if (row.lab) out.__lab = row.lab;
              if (row.price) out.__price = row.price;
              return out;
            });
          });
          items = combos.map(function(c, i) {
            var im = c.__img || baseImg;
            var lab = c.__lab || "";
            var pr = c.__price || basePrice;
            delete c.__img; delete c.__lab; delete c.__price;
            return { id: "mob-" + (i + 1), price: pr > 0 ? pr : basePrice, in_stock: true, attrs: c, image: im, image_label: lab };
          });
        }
        done({ attributes: attrs, items: items, selected: selected });
      }
      function stepGroup() {
        if (gi >= groups.length) { finalize(); return; }
        var gr = groups[gi];
        var label = getGroupLabel(gr);
        var curSv = gr.el.querySelector('[class*="skuValue--"]');
        var origName = clean((curSv || {}).textContent || "").replace(/^:\s*/, "");
        scanned.push({ label: label, origName: origName, entries: [] });
        si = 0;
        stepSwatch();
      }
      function stepSwatch() {
        var gr = groups[gi];
        if (si >= gr.swatches.length) { gi++; stepGroup(); return; }
        var idx = si++;
        var swEl = gr.swatches[idx];
        var imgEl = swEl.querySelector("img");
        var imgUrl = imgEl ? normImg(imgEl.currentSrc || imgEl.src || imgEl.getAttribute("data-src")) : "";
        var skuId = swEl.getAttribute("data-sku-col") || ("mob-" + (gi + 1) + "-" + (idx + 1));
        try { swEl.click(); } catch (e) {}
        setTimeout(function() {
          var name = getActiveValue(gr, swEl, idx);
          var gEntries = scanned[gi].entries;
          var exists = gEntries.some(function(e) { return e.name === name; });
          if (exists) name = name + " #" + (idx + 1);
          var livePrice = readLiveMobilePrice();
          gEntries.push({ id: skuId, name: name, price: livePrice, image: imgUrl });
          stepSwatch();
        }, 85);
      }
      stepGroup();
    } catch (e) {
      done(null);
    }
  }
  function needsMobileSwatchScan(merged) {
    var items = (merged && merged.variations && merged.variations.items) || [];
    if (!items.length) return true;
    var hasGeneric = items.some(function(it) {
      var a = it.attrs || {};
      return Object.keys(a).some(function(k) { return /^Option \d+${'$'}/i.test(String(a[k] || "")); });
    });
    return hasGeneric;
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
          if (needsMobileSwatchScan(merged)) {
            scanMobileSwatches(merged, function(scannedVars) {
              if (scannedVars && scannedVars.items && scannedVars.items.length) {
                merged.variations = scannedVars;
              }
              finish(merged, slimHtml(merged));
            });
          } else {
            finish(merged, slimHtml(merged));
          }
        }, 500);
      }, 650);
    }, 650);
  }, 600);
})();
""".trimIndent()

    val ROBOT_EXTRACT_JS: String = """
(function(){
  try {
    var href = String(location.href || "");
    var host = String(location.hostname || "").toLowerCase();
    var isAmz = /(^|\.)amazon\.(com|ca|com\.mx|com\.br|co\.uk|de|fr|it|es|nl|se|pl|be|ie|co\.za|in|co\.jp|com\.au|sg|ae|sa|eg|com\.tr|cn)${'$'}/i.test(host);
    var bodyText = "";
    try { bodyText = String((document.body && document.body.innerText) || "").slice(0, 4000); } catch (e) {}
    var isCaptcha = /\/punish|baxia|_____tmd_____|sec\.aliexpress|\/errors\/validatecaptcha|\/captcha/i.test(href) ||
      /slide to verify|verify you are human|unusual traffic|security verification|robot check|please slide|enter the characters you see below|not a robot|continue shopping/i.test(bodyText);
    if (isCaptcha) {
      if (window.AndroidBridge && window.AndroidBridge.onRobotCaptcha) {
        window.AndroidBridge.onRobotCaptcha((isAmz ? "Amazon" : "AliExpress") + " verification page detected");
      }
      return;
    }

    function parseSoldCount(txt, amzMode) {
      var s = String(txt || "");
      var m = null;
      if (amzMode) {
        m = s.match(/([0-9][0-9.,]*)\s*([kKmM])?\s*\+?\s*bought\s+in\s+past\s+month/i);
      } else {
        m = s.match(/([0-9][0-9.,]*)\s*([kKmM])?\s*\+?\s*(?:sold|orders?)/i);
        if (!m) {
          m = s.match(/(?:sold|orders?)\s*:?\s*([0-9][0-9.,]*)\s*([kKmM])?\s*\+?/i);
        }
      }
      if (!m) return 0;
      var num = parseFloat(String(m[1]).replace(/,/g, ""));
      if (!isFinite(num) || num <= 0) return 0;
      var suf = (m[2] || "").toLowerCase();
      if (suf === "k") num *= 1000;
      else if (suf === "m") num *= 1000000;
      return Math.round(num);
    }

    function parseRating(txt, amzMode) {
      var s = String(txt || "");
      var m = amzMode
        ? s.match(/([1-4]\.[0-9]|5\.0|5)\s*out\s+of\s+5\s+stars/i)
        : s.match(/(?:\b|[^0-9.])([1-4]\.[0-9]|5\.0)\b(?:\s*\(\d+\))?/);
      if (!m) return 0;
      var r = parseFloat(m[1]);
      return (isFinite(r) && r >= 1.0 && r <= 5.0) ? r : 0;
    }

    function parsePrice(txt) {
      var s = String(txt || "").replace(/,/g, "");
      var m = s.match(/(?:US\s*\${'$'}|\${'$'}|USD\s*|£|€)\s*([0-9]+(?:\.[0-9]{1,2})?)/i);
      if (!m) return 0;
      var p = parseFloat(m[1]);
      return isFinite(p) ? p : 0;
    }

    function extractAmazonCards() {
      var nodes = document.querySelectorAll('[data-component-type="s-search-result"][data-asin]');
      var byId = {};
      var order = [];

      for (var i = 0; i < nodes.length; i++) {
        var card = nodes[i];
        var asin = String(card.getAttribute("data-asin") || "").trim().toUpperCase();
        if (!/^[A-Z0-9]{10}${'$'}/.test(asin) || byId[asin]) continue;

        var text = String(card.innerText || "").replace(/\s+/g, " ").trim();
        var soldCount = parseSoldCount(text, true);

        var ratingText = "";
        var ratingEl = card.querySelector('[aria-label*="out of 5 stars"]');
        if (ratingEl) ratingText = String(ratingEl.getAttribute("aria-label") || "");
        if (!ratingText) {
          var revBlock = card.querySelector('[data-cy="reviews-block"]');
          if (revBlock) ratingText = String(revBlock.innerText || "");
        }
        var rating = parseRating(ratingText || text, true);

        var price = 0;
        var csaPrice = card.querySelector('[data-csa-c-price-to-pay]');
        if (csaPrice) {
          var cv = parseFloat(String(csaPrice.getAttribute("data-csa-c-price-to-pay") || "").replace(/,/g, ""));
          if (isFinite(cv) && cv > 0) price = cv;
        }
        if (!price) {
          var priceEl = card.querySelector('[data-cy="price-recipe"] .a-price:not(.a-text-price) .a-offscreen,.a-price:not(.a-text-price) .a-offscreen');
          if (priceEl) price = parsePrice(priceEl.textContent || priceEl.innerText || "");
        }
        var isFreebie = price > 0 && price <= 0.05;

        var title = "";
        var titleEl = card.querySelector('[data-cy="title-recipe"] h2,h2 span,h2');
        if (titleEl) {
          title = String(titleEl.innerText || titleEl.textContent || "").replace(/\s+/g, " ").trim();
        }
        if (!title) {
          var img = card.querySelector("img.s-image[alt],img[alt]");
          if (img) title = String(img.getAttribute("alt") || "").replace(/\s+/g, " ").trim();
        }
        if (!title) title = text.slice(0, 120);

        var cleanHost = host || "www.amazon.com";
        var cleanUrl = "https://" + cleanHost + "/dp/" + asin;

        byId[asin] = {
          item_id: asin,
          url: cleanUrl,
          title: title.slice(0, 140),
          sold_count: soldCount,
          rating: rating,
          price: price,
          is_freebie: isFreebie
        };
        order.push(asin);
      }

      var cards = [];
      for (var k = 0; k < order.length; k++) cards.push(byId[order[k]]);
      return cards;
    }

    function extractAllCards() {
      if (isAmz) return extractAmazonCards();
      var links = document.querySelectorAll('a[href*="/item/"]');
      var byId = {};
      var order = [];

      for (var i = 0; i < links.length; i++) {
        var a = links[i];
        var rawHref = String(a.getAttribute("href") || a.href || "");
        var idMatch = rawHref.match(/\/item\/(\d{6,20})/i);
        if (!idMatch) continue;
        var itemId = idMatch[1];
        if (byId[itemId]) continue;

        // Walk upward to the largest container that still holds ONLY this single item ID.
        var card = a;
        var cur = a.parentElement;
        var depth = 0;
        while (cur && cur !== document.body && depth < 7) {
          var innerLinks = cur.querySelectorAll('a[href*="/item/"]');
          var distinct = {};
          var distinctCount = 0;
          for (var j = 0; j < innerLinks.length; j++) {
            var mh = String(innerLinks[j].getAttribute("href") || innerLinks[j].href || "").match(/\/item\/(\d{6,20})/i);
            if (mh && !distinct[mh[1]]) {
              distinct[mh[1]] = 1;
              distinctCount++;
              if (distinctCount > 1) break;
            }
          }
          if (distinctCount === 1) {
            card = cur;
            cur = cur.parentElement;
            depth++;
          } else {
            break;
          }
        }

        var text = String((card && card.innerText) || a.innerText || "").replace(/\s+/g, " ").trim();
        var soldCount = parseSoldCount(text, false);
        var rating = parseRating(text, false);
        var price = parsePrice(text);
        var isFreebie = /free\s+with\s+any\s+purchase/i.test(text) ||
          (/free\s+gift/i.test(text) && (price <= 0.05 || /\${'$'}0\.0[01]\b/.test(text))) ||
          /\bUS\s*\${'$'}\s*0\.0[01]\b|\${'$'}\s*0\.0[01]\b/i.test(text);

        var title = "";
        var titleEl = card.querySelector("h1,h2,h3,[title],[class*='title']");
        if (titleEl) {
          title = String(titleEl.getAttribute("title") || titleEl.innerText || "").replace(/\s+/g, " ").trim();
        }
        if (!title) {
          var img = card.querySelector("img[alt]");
          if (img) title = String(img.getAttribute("alt") || "").replace(/\s+/g, " ").trim();
        }
        if (!title) title = text.slice(0, 120);

        var alxHost = location.hostname || "www.aliexpress.us";
        if (alxHost.indexOf("m.") === 0) alxHost = "www." + alxHost.slice(2);
        else if (alxHost.indexOf("www.") !== 0 && /aliexpress\./i.test(alxHost)) alxHost = "www." + alxHost;
        var cleanUrl = "https://" + alxHost + "/item/" + itemId + ".html";

        byId[itemId] = {
          item_id: itemId,
          url: cleanUrl,
          title: title.slice(0, 140),
          sold_count: soldCount,
          rating: rating,
          price: price,
          is_freebie: isFreebie
        };
        order.push(itemId);
      }

      var cards = [];
      for (var k = 0; k < order.length; k++) cards.push(byId[order[k]]);
      return cards;
    }

    var scrollsDone = 0;
    var maxScrolls = 4;
    function stepScroll() {
      scrollsDone++;
      var h = Math.max(document.body ? document.body.scrollHeight : 0, 2400);
      var target = Math.min(h, Math.round(h * (scrollsDone / maxScrolls)));
      try { window.scrollTo(0, target); } catch (e) {}
      if (scrollsDone < maxScrolls) {
        setTimeout(stepScroll, 950);
      } else {
        setTimeout(function() {
          try { window.scrollTo(0, 0); } catch (e) {}
          var cards = extractAllCards();
          if (window.AndroidBridge && window.AndroidBridge.onRobotCards) {
            window.AndroidBridge.onRobotCards(JSON.stringify({
              ok: true,
              url: href,
              cards: cards
            }));
          }
        }, 900);
      }
    }
    stepScroll();
  } catch (err) {
    if (window.AndroidBridge && window.AndroidBridge.onRobotCards) {
      window.AndroidBridge.onRobotCards(JSON.stringify({
        ok: false,
        error: String(err && err.message ? err.message : err),
        cards: []
      }));
    }
  }
})();
""".trimIndent()
}
