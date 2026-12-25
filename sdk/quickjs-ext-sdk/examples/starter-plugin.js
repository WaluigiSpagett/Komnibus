/**
 * Starter template for a Komnibus QuickJS sandboxed plugin.
 * Host bridge functions available globally:
 *   - hostHttpGet(url, headersJson) -> JSON { status, body, finalUrl }
 *   - hostHtmlSelect(html, cssQuery) -> JSON [{ text, html, attrs }]
 *   - hostStorageGet(key) / hostStorageSet(key, value)
 */

const BASE_URL = "https://example.org";

globalThis.komnibusPlugin = {
  manifest: {
    id: "starter-public-domain",
    name: "Starter Open Catalog",
    language: "en",
    formats: ["WESTERN_COMIC"],
    supportsLatest: true,
  },

  getPopular(page) {
    const resp = JSON.parse(hostHttpGet(`${BASE_URL}/catalog?page=${page}`, "{}"));
    const cards = JSON.parse(hostHtmlSelect(resp.body, ".series-card a"));
    return {
      items: cards.map((card) => ({
        sourceKey: card.attrs.href || "",
        title: card.text || "Untitled",
        coverUrl: card.attrs["data-cover"] || null,
        format: "WESTERN_COMIC",
      })),
      hasNextPage: cards.length > 0,
    };
  },

  getLatest(page) {
    return this.getPopular(page);
  },

  search(query, page) {
    const encoded = encodeURIComponent(query);
    const resp = JSON.parse(hostHttpGet(`${BASE_URL}/search?q=${encoded}&page=${page}`, "{}"));
    const cards = JSON.parse(hostHtmlSelect(resp.body, ".series-card a"));
    return {
      items: cards.map((card) => ({
        sourceKey: card.attrs.href || "",
        title: card.text || "Untitled",
        coverUrl: card.attrs["data-cover"] || null,
        format: "WESTERN_COMIC",
      })),
      hasNextPage: false,
    };
  },

  getWorkDetails(workKey) {
    const resp = JSON.parse(hostHttpGet(`${BASE_URL}${workKey}`, "{}"));
    const titleNode = JSON.parse(hostHtmlSelect(resp.body, "h1.series-title"))[0];
    const summaryNode = JSON.parse(hostHtmlSelect(resp.body, ".series-summary"))[0];
    return {
      sourceKey: workKey,
      title: titleNode ? titleNode.text : workKey,
      summary: summaryNode ? summaryNode.text : null,
      format: "WESTERN_COMIC",
    };
  },

  getEntries(workKey) {
    const resp = JSON.parse(hostHttpGet(`${BASE_URL}${workKey}`, "{}"));
    const rows = JSON.parse(hostHtmlSelect(resp.body, ".issue-list a"));
    return rows.map((row, idx) => ({
      sourceKey: row.attrs.href || "",
      title: row.text || `Issue #${idx + 1}`,
      number: idx + 1,
      type: "ISSUE",
    }));
  },

  getPageList(entryKey) {
    const resp = JSON.parse(hostHttpGet(`${BASE_URL}${entryKey}`, "{}"));
    const imgs = JSON.parse(hostHtmlSelect(resp.body, ".reader-pages img"));
    return imgs.map((img, idx) => ({
      index: idx,
      imageUrl: img.attrs["data-src"] || img.attrs.src || "",
      headers: { Referer: BASE_URL },
    }));
  },
};
