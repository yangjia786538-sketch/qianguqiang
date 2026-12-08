// Images belong to the ticket being viewed. Never fall back to mini-program settings.
export function productMapImages(product) {
  return [
    { key: 'scenic', label: '景区图', url: product?.mapUrl || '', icon: 'document' },
    { key: 'seat', label: '座位图', url: product?.seatMapUrl || '', icon: 'ticket' }
  ].filter(image => typeof image.url === 'string' && image.url.trim());
}
