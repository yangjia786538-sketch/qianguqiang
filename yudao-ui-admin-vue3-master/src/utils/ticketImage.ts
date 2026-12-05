/** Compress ticket artwork before uploading; keep transparent images transparent. */
export async function optimizeTicketImage(file: File, maxEdge = 1600): Promise<File> {
  if (!['image/jpeg', 'image/png'].includes(file.type) || file.size < 128 * 1024) return file
  const url = URL.createObjectURL(file)
  try {
    const image = new Image()
    await new Promise<void>((resolve, reject) => {
      image.onload = () => resolve()
      image.onerror = reject
      image.src = url
    })
    const { naturalWidth: width, naturalHeight: height } = image
    if (!width || !height || width * height > 24000000) return file
    const scale = maxEdge > 0 ? Math.min(1, maxEdge / Math.max(width, height)) : 1
    const canvas = document.createElement('canvas')
    canvas.width = Math.max(1, Math.round(width * scale))
    canvas.height = Math.max(1, Math.round(height * scale))
    const context = canvas.getContext('2d', { willReadFrequently: file.type === 'image/png' })
    if (!context) return file
    context.drawImage(image, 0, 0, canvas.width, canvas.height)
    let transparent = false
    if (file.type === 'image/png') {
      const pixels = context.getImageData(0, 0, canvas.width, canvas.height).data
      for (let i = 3; i < pixels.length; i += 4) {
        if (pixels[i] < 255) { transparent = true; break }
      }
    }
    const type = transparent ? 'image/png' : 'image/jpeg'
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, type, 0.86))
    if (!blob || blob.size >= file.size * 0.9) return file
    const name = file.name.replace(/\.[^.]+$/, '') + (transparent ? '.png' : '.jpg')
    return new File([blob], name, { type, lastModified: file.lastModified })
  } catch {
    // Image optimization must not break a valid upload on an older browser.
    return file
  } finally {
    URL.revokeObjectURL(url)
  }
}
