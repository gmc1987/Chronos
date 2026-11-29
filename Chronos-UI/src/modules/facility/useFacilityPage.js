import { reactive, ref, watch } from 'vue'

export function useFacilityPage(organizationId, fetchPage, defaults) {
  const filters = reactive({ ...defaults })
  const applied = ref({ ...defaults })
  const rows = ref([])
  const page = ref(1)
  const size = ref(10)
  const total = ref(0)
  const loading = ref(false)
  let generation = 0

  async function load() {
    const version = ++generation
    if (!organizationId.value) {
      loading.value = false
      rows.value = []
      total.value = 0
      return
    }
    loading.value = true
    try {
      const { data } = await fetchPage({
        organizationId: organizationId.value, ...applied.value, page: page.value - 1, size: size.value,
      })
      if (version !== generation) return
      if (page.value > Math.max(1, data.totalPages)) {
        page.value = Math.max(1, data.totalPages)
        return
      }
      rows.value = data.content
      total.value = data.totalElements
    } catch {
      // The common HTTP client displays the failure.
    } finally {
      if (version === generation) loading.value = false
    }
  }

  function search() {
    applied.value = { ...filters }
    if (page.value !== 1) page.value = 1
    else return load()
  }

  function reset() {
    Object.assign(filters, defaults)
    return search()
  }

  watch([page, size], load)
  watch(organizationId, () => {
    rows.value = []
    total.value = 0
    if (page.value !== 1) page.value = 1
    else load()
  }, { immediate: true })

  return { filters, applied, rows, page, size, total, loading, load, search, reset }
}
