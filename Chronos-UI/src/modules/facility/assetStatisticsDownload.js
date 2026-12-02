export async function collectAssetPages(fetchPage) {
  const size = 100
  const first = await fetchPage(0, size)
  const rows = [...first.content]
  for (let page = 1; page < first.totalPages; page++) {
    rows.push(...(await fetchPage(page, size)).content)
  }
  return rows
}

export function downloadAssetFile(name, url) {
  const link = document.createElement('a')
  link.href = url
  link.download = name
  link.click()
}

export function downloadAssetCsv(name, records) {
  const content = records.map(row => row.map(cell => {
    const value = String(cell ?? '')
    const safe = typeof cell === 'string' && /^\s*[=+@-]|^[\t\r\n]/u.test(value) ? "'" + value : value
    return '"' + safe.replaceAll('"', '""') + '"'
  }).join(',')).join('\r\n')
  const url = URL.createObjectURL(new Blob(['\uFEFF', content], { type: 'text/csv;charset=utf-8' }))
  downloadAssetFile(name, url)
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
