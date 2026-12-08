// Keep catalogue cards at the merchandising-product level. Raw product IDs remain
// attached to variants so dates, inventory and orders still use exact ticket IDs.
export function catalogGroupKey(product) {
  if (product.goodsId != null) return `goods:${product.channelId || ''}:${product.goodsId}`;
  const suffix = product.sessionLabel ? ` · ${product.sessionLabel}` : '';
  if (!product.scheduled || !suffix || !product.name.endsWith(suffix)) return `product:${product.id}`;
  return JSON.stringify(['legacy-goods', product.channelId || '', product.name.slice(0, -suffix.length), product.coverUrl || '', product.description || '', product.mapUrl || '', product.seatMapUrl || '']);
}
export function relatedCatalogProducts(products, product) {
  const key = catalogGroupKey(product);
  return products.filter(item => catalogGroupKey(item) === key);
}
export function groupCatalogProducts(products) {
  const groups = new Map();
  for (const product of products) {
    const key = catalogGroupKey(product);
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(product);
  }
  return [...groups.values()].map(variants => {
    const available = variants.filter(p => p.scheduled ? p.fromPrice != null : Number(p.available) > 0);
    const representative = available[0] || variants[0];
    const prices = available.map(p => p.scheduled ? p.fromPrice : p.price).filter(p => Number.isFinite(p));
    const areas = [...new Set(variants.map(p => p.areaName).filter(Boolean))];
    const times = [...new Set(variants.map(p => p.sessionLabel?.split(' / ')[0]).filter(t => /^\d{1,2}:\d{2}$/.test(t || '')))];
    const suffix = representative.sessionLabel ? ` · ${representative.sessionLabel}` : '';
    const name = representative.goodsName || (suffix && representative.name.endsWith(suffix) ? representative.name.slice(0,-suffix.length) : representative.name);
    return {...representative, name, variants, fromPrice: prices.length ? Math.min(...prices) : null,
      price: prices.length ? Math.min(...prices) : representative.price,
      areaName: areas.length > 1 ? `${areas.length}个区域可选` : areas[0] || '',
      sessionLabel: variants.length > 1 ? [times.length ? `${times.length}个场次` : '', areas.length ? `${areas.length}个区域` : '', '进入选择日期与票种'].filter(Boolean).join(' · ') : representative.sessionLabel};
  });
}
