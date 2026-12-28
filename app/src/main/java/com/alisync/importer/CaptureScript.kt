package com.alisync.importer

object CaptureScript {
    val JS: String = """
(function(){
  var sent = false;
  function finish(payload, html) {
    if (sent) return;
    sent = true;
    try {
      AndroidBridge.onCaptured(JSON.stringify({ url: location.href, payload: payload, html: html }));
    } catch (e) {
      AndroidBridge.onCaptureError(String(e && e.message ? e.message : e));
    }
  }
  function clean(s) {
    return String(s || "").replace(/\s+/g, " ").trim();
  }
  function normImg(u) {
    u = String(u || "").trim();
    if (!u) return "";
    if (u.indexOf("//") === 0) u = "https:" + u;
    if (!/^https?:\/\//i.test(u)) return "";
    u = u.replace(/\.(jpg|jpeg|png|webp)_\d+x\d+[^\/]*${'$'}/i, ".${'$'}1")
         .replace(/_\d+x\d+(?:q\d+)?\.(jpg|jpeg|png|webp)(?:_\.avif)?${'$'}/i, ".${'$'}1")
         .replace(/_\.avif${'$'}/i, "").replace(/_\.webp${'$'}/i, "")
         .replace(/(\/kf\/[A-Za-z0-9]+)\/[^\/]+\.(jpg|jpeg|png|webp)${'$'}/i, "${'$'}1.${'$'}2");
    return u;
  }
  function parseMoney(t) {
    var m = String(t || "").replace(/,/g, "").match(/(?:US\s*\${'$'}|\${'$'}|USD\s*)?([0-9]+(?:\.[0-9]{1,2})?)/i);
    return m ? parseFloat(m[1]) : 0;
  }
  function stripJunk(h) {
    return String(h || "")
      .replace(/<style\b[^>]*>[\s\S]*?<\/style>/gi, "")
      .replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi, "")
      .trim();
  }
  function getDescHtml() {
    var root = document.querySelector('#product-description, [data-pl="product-description"], [class*="description--product-description"], [class*="extend--content"], [class*="detail-desc-decorate-richtext"], #nav-description');
    var best = "";
    function check(node) {
      if (!node) return;
      if (node.shadowRoot) {
        var sh = stripJunk(node.shadowRoot.innerHTML);
        if (sh.length > best.length && (sh.replace(/<[^>]+>/g, "").trim().length > 20 || /<img\b/i.test(sh))) best = sh;
      }
      if (node.tagName === "TEMPLATE" && node.content) {
        var tw = document.createElement("div");
        tw.appendChild(node.content.cloneNode(true));
        var th = stripJunk(tw.innerHTML);
        if (th.length > best.length && (th.replace(/<[^>]+>/g, "").trim().length > 20 || /<img\b/i.test(th))) best = th;
      }
    }
    if (root) {
      check(root);
      if (root.querySelectorAll) root.querySelectorAll("*").forEach(check);
      if (best) return best;
      var light = stripJunk(root.innerHTML);
      if (light.replace(/<[^>]+>/g, "").trim().length > 40 || /<img\b/i.test(light)) return light;
    }
    document.querySelectorAll('[class*="extend--"], [class*="description--"], #product-description, template').forEach(function(n) {
      check(n);
      if (n.querySelectorAll) n.querySelectorAll("*").forEach(check);
    });
    return best;
  }
  function capture() {
    var rp = (window.runParams && window.runParams.data) ? window.runParams.data : (window.runParams || {});
    var idm = location.pathname.match(/\/(?:item|i)\/(\d{6,20})/);
    var itemId = idm ? idm[1] : String((rp.productInfoComponent && rp.productInfoComponent.id) || "");

    var titleEl = document.querySelector('[data-pl="product-title"], h1[class*="title--line"], h1, [class*="title--title"], [class*="product-title-text"]');
    var ogTitle = (document.querySelector('meta[property="og:title"]') || {}).content || "";
    var title = clean((rp.productInfoComponent && rp.productInfoComponent.subject) || (titleEl ? titleEl.textContent : ogTitle));
    title = title.replace(/\s*-\s*AliExpress(?:\s+\d+)?\s*${'$'}/i, "");

    var price = 0;
    if (rp.priceComponent) {
      var dp = rp.priceComponent.discountPrice || rp.priceComponent.origPrice;
      if (dp && dp.minAmount && dp.minAmount.value) price = parseFloat(dp.minAmount.value);
      else if (dp && dp.minActivityAmount && dp.minActivityAmount.value) price = parseFloat(dp.minActivityAmount.value);
    }
    if (!price) {
      var pEl = document.querySelector('[class*="price--currentPriceText"], [class*="product-price-current"], [data-pl="product-price"], [class*="price--current--"], [class*="es--wrap--"]');
      if (pEl) price = parseMoney(pEl.textContent);
    }
    if (!price) {
      var ogPrice = (document.querySelector('meta[property="product:price:amount"]') || {}).content;
      if (ogPrice) price = parseMoney(ogPrice);
    }

    var images = [], seen = {}, seenKf = {};
    function addImg(u, im) {
      if (im) {
        if (im.closest && im.closest('[class*="video"], [class*="play"], [data-role*="video"]')) return;
        if (im.naturalWidth > 0 && im.naturalWidth < 120 && im.naturalHeight > 0 && im.naturalHeight < 120) return;
      }
      u = normImg(u);
      if (!u || seen[u] || /video|play[-_]?btn|play[-_]?icon|triangle|icon|sprite|logo|avatar|spacer|pixel|20x20|48x48|64x64|96x96/i.test(u)) return;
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
    if (window._d_c_ && window._d_c_.DCData && Array.isArray(window._d_c_.DCData.imagePathList)) {
      window._d_c_.DCData.imagePathList.forEach(function(u) { addImg(u, null); });
    }
    document.querySelectorAll('[class*="slider--img"] img, [class*="slider--item"] img, [class*="image-view-magnifier"] img, [class*="image-slider"] img, [class*="gallery"] img').forEach(function(im) {
      addImg(im.currentSrc || im.src || im.getAttribute("data-src"), im);
    });
    var ogImg = (document.querySelector('meta[property="og:image"]') || {}).content;
    if (ogImg) addImg(ogImg, null);

    var specs = {};
    function addSpec(k, v) {
      k = clean(k).replace(/:${'$'}/, "");
      v = clean(v);
      if (k && v && !specs[k] && !/^(customer reviews|choice|ships from|free shipping)${'$'}/i.test(k)) specs[k] = v;
    }
    if (rp.productPropComponent && Array.isArray(rp.productPropComponent.props)) {
      rp.productPropComponent.props.forEach(function(p) { addSpec(p.attrName, p.attrValue); });
    }
    document.querySelectorAll('[class*="specification--prop"]').forEach(function(p) {
      var k = (p.querySelector('[class*="specification--title"]') || {}).textContent;
      var v = (p.querySelector('[class*="specification--desc"]') || {}).textContent;
      addSpec(k, v);
    });
    document.querySelectorAll('[class*="specification"] table tr, #nav-specification table tr').forEach(function(tr) {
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
    if (!cat.length) {
      document.querySelectorAll('script[type="application/ld+json"]').forEach(function(sc) {
        try {
          var ld = JSON.parse(sc.textContent || "");
          var list = Array.isArray(ld["@graph"]) ? ld["@graph"] : [ld];
          list.forEach(function(e) {
            if (e && e["@type"] === "BreadcrumbList" && Array.isArray(e.itemListElement)) {
              e.itemListElement.forEach(function(it) {
                var nm = clean(it.name || (it.item && it.item.name) || "");
                if (nm && !/^(home|all categories|aliexpress)${'$'}/i.test(nm) && cat.indexOf(nm) < 0) cat.push(nm);
              });
            }
          });
        } catch (x) {}
      });
    }

    var store = clean((rp.sellerComponent && rp.sellerComponent.storeName) || (document.querySelector('[class*="store-detail--storeName"], [class*="store-info--name"]') || {}).textContent || "");
    var brand = specs["Brand Name"] || specs["Brand"] || "";
    if (!brand && store) {
      var bm = store.match(/^([A-Za-z0-9][A-Za-z0-9&\- ]{1,24}?)\s+(?:Official\s+)?Store${'$'}/i);
      if (bm) brand = bm[1];
    }
    if (!brand) {
      var tm = title.match(/^([A-Z][A-Z0-9\-]{2,18})\s+/);
      if (tm && !/^(NEW|HOT|USB|LED|LCD|DIY|OEM|PRO|MAX|MINI|FAST|FREE)${'$'}/.test(tm[1])) brand = tm[1];
    }

    // Variations: prefer exact runParams SKU matrix, fall back to rendered DOM swatches.
    var attrs = {}, items = [], selected = {};
    var skuComp = rp.skuComponent || {};
    var props = skuComp.productSKUPropertyList || [];
    var skuPrices = (rp.priceComponent && rp.priceComponent.skuPriceList) ? rp.priceComponent.skuPriceList : (skuComp.skuPriceList || []);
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
      document.querySelectorAll('[class*="sku-item--property"]').forEach(function(g) {
        var raw = clean((g.querySelector('[class*="sku-item--title"]') || {}).textContent || "");
        var parts = raw.split(":");
        var label = clean(parts[0]);
        if (!label) return;
        if (parts[1]) selected[label] = clean(parts.slice(1).join(":"));
        var vals = [];
        g.querySelectorAll('[class*="sku-item--image"], [class*="sku-item--text"]').forEach(function(el) {
          var im = el.querySelector("img");
          var val = im ? clean(im.alt || el.title) : clean(el.textContent);
          if (!val) return;
          if (vals.indexOf(val) < 0) vals.push(val);
          if (im) {
            pics[label] = pics[label] || {};
            pics[label][val] = normImg(im.currentSrc || im.src);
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
  function slimHtml(payload) {
    var dw = payload.description_html ? ('<div class="wcalx-shadow-desc">' + payload.description_html + '</div>') : '';
    var safeJson = JSON.stringify(payload).replace(/<\//g, "<\\/");
    return '<!doctype html><html><head><script id="wcalx-captured" type="application/json">' + safeJson + '</script></head><body>' + dw + '</body></html>';
  }
  // Brief scroll pass triggers lazy-loaded specifications & Shadow DOM description.
  var h = Math.max(document.body ? document.body.scrollHeight : 0, 2400);
  var origY = window.scrollY || 0;
  window.scrollTo(0, h * 0.45);
  setTimeout(function() {
    window.scrollTo(0, h * 0.82);
    setTimeout(function() {
      window.scrollTo(0, origY);
      setTimeout(function() {
        var payload = capture();
        finish(payload, slimHtml(payload));
      }, 450);
    }, 650);
  }, 650);
})();
""".trimIndent()
}
