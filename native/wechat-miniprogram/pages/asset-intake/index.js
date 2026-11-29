const api = require('../../services/request')
const endpoint = '/portal/facility/asset-intake'

Page({
  data: { organizations: [], categories: [], sources: [], venues: [], org: -1, category: -1, source: -1,
    venue: null, keyword: '', page: 0, pages: 0, photo: '', name: '', quantity: '1', reason: '', busy: false },
  async onLoad() {
    const [organizations, categories, sources] = await Promise.all([
      api.get('/admin/organizations/options'), api.get('/dicts/list?dictCode=FACILITY_ASSET_TYPE'),
      api.get('/dicts/list?dictCode=FACILITY_ASSET_SOURCE')
    ])
    this.setData({ organizations, categories: categories.filter(row => row.status === 1),
      sources: sources.filter(row => row.status === 1), org: organizations.length === 1 ? 0 : -1 })
    if (this.data.org === 0) this.loadVenues()
  },
  pickOrg(event) {
    this.setData({ org: Number(event.detail.value), venue: null, venues: [], page: 0, keyword: '' })
    this.loadVenues()
  },
  select(event) { this.setData({ [event.currentTarget.dataset.field]: Number(event.detail.value) }) },
  input(event) { this.setData({ [event.currentTarget.dataset.field]: event.detail.value }) },
  search() { this.setData({ page: 0 }); this.loadVenues() },
  move(event) {
    this.setData({ page: this.data.page + Number(event.currentTarget.dataset.delta) })
    this.loadVenues()
  },
  async loadVenues() {
    const organization = this.data.organizations[this.data.org]?.id
    if (!organization) return
    const check = (this.searchVersion || 0) + 1
    this.searchVersion = check
    const data = await api.get('/admin/facility/governance/assets/directory-options?kind=VENUE&organizationId='
      + encodeURIComponent(organization) + '&keyword=' + encodeURIComponent(this.data.keyword) + '&size=10&page=' + this.data.page)
    if (this.searchVersion === check) this.setData({ venues: data.content, pages: data.totalPages })
  },
  pickVenue(event) { this.setData({ venue: this.data.venues[Number(event.currentTarget.dataset.index)] }) },
  async capture() {
    const { tempFiles } = await wx.chooseMedia({ count: 1, mediaType: ['image'], sourceType: ['camera', 'album'], sizeType: ['compressed'] })
    this.setData({ photo: tempFiles[0]?.tempFilePath || '' })
  },
  async submit() {
    const s = this.data
    if (s.busy || s.requestId) return
    const quantity = Number(s.quantity)
    if (!s.photo || !s.name.trim() || !s.reason.trim() || s.org < 0 || s.category < 0 || s.source < 0 || !s.venue
        || !Number.isInteger(quantity) || quantity < 1 || quantity > 50) {
      return wx.showToast({ title: '请填写完整信息、拍照并录入 1 至 50 件', icon: 'none' })
    }
    this.setData({ busy: true })
    try {
      if (!this.clientKey) {
        const random = await new Promise((resolve, reject) => wx.getRandomValues({ length: 16, success: resolve, fail: reject }))
        const bytes = new Uint8Array(random.randomValues)
        bytes[6] = (bytes[6] & 15) | 64
        bytes[8] = (bytes[8] & 63) | 128
        const hex = Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('')
        this.clientKey = hex.replace(/^(........)(....)(....)(....)(............)$/, '$1-$2-$3-$4-$5')
      }
      const requestId = await api.upload(endpoint, s.photo, false, {
        organizationId: s.organizations[s.org].id, clientKey: this.clientKey, assetName: s.name,
        category: s.categories[s.category].dictValue, source: s.sources[s.source].dictValue,
        venueId: s.venue.id, quantity: String(quantity), reason: s.reason
      })
      this.setData({ requestId })
    } catch (error) {
      wx.showToast({ title: error.message || '提交失败，请重试', icon: 'none' })
    } finally { this.setData({ busy: false }) }
  }
})
