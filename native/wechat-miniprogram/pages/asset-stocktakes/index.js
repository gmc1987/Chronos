const api = require('../../services/request')
const endpoint = '/portal/facility/asset-stocktakes/groups'
const states = { OPEN: '待领取', COUNTING: '盘点中', REVIEW: '待复核', RECOUNT: '待重盘', APPROVED: '已通过' }
const filters = ['全部状态', ...Object.values(states)]
const results = ['在用', '损坏', '其他']
const resultCodes = ['IN_USE', 'DAMAGED', 'OTHER']
const itemStates = { PENDING: '未盘点', IN_USE: '在用', DAMAGED: '损坏', OTHER: '其他', MISSING: '未找到' }

Page({
  data: {
    groups: [], items: [], group: null, page: 0, total: 0, itemPage: 0, itemTotal: 0,
    keyword: '', itemKeyword: '', itemPending: false, filters, filter: 0, loading: false, busy: false,
    results, scanning: false, scanned: null, result: 0, remark: '', error: ''
  },
  onLoad() { this.loadGroups() },
  onHide() { this.closeCamera() },
  query(q) { return '&keyword=' + encodeURIComponent(q.trim()) },
  async loadGroups() {
    const status = Object.keys(states)[this.data.filter - 1] || ''
    this.setData({ loading: true, error: '' })
    try {
      const data = await api.get(endpoint + '?size=10&page=' + this.data.page + '&status=' + status + this.query(this.data.keyword))
      const groups = data.content.map(row => ({ ...row, statusLabel: states[row.status] }))
      const group = groups.find(row => row.id === this.data.group?.id) || this.data.group
      this.setData({ groups, total: data.totalPages, group, editable: ['COUNTING', 'RECOUNT'].includes(group?.status) })
    } catch (error) { this.fail(error) }
    finally { this.setData({ loading: false }) }
  },
  find(e) { this.setData({ keyword: e.detail.value, page: 0 }, () => this.loadGroups()) },
  filter(e) { this.setData({ filter: Number(e.detail.value), page: 0 }, () => this.loadGroups()) },
  move(e) {
    const page = this.data.page + Number(e.currentTarget.dataset.delta)
    if (page >= 0 && page < this.data.total) this.setData({ page }, () => this.loadGroups())
  },
  async open(e) {
    const group = this.data.groups.find(row => row.id === e.currentTarget.dataset.id)
    this.setData({ group, editable: ['COUNTING', 'RECOUNT'].includes(group.status), items: [], itemPage: 0, itemKeyword: '', itemPending: false })
    await this.loadItems()
  },
  back() { this.closeCamera(); this.setData({ group: null, error: '' }); this.loadGroups() },
  async loadItems() {
    try {
      const data = await api.get(endpoint + '/' + this.data.group.id + '/items?size=10&page=' + this.data.itemPage
        + '&status=' + (this.data.itemPending ? 'PENDING' : '') + this.query(this.data.itemKeyword))
      this.setData({ items: data.content.map(row => ({ ...row, resultLabel: itemStates[row.result || 'PENDING'] })), itemTotal: data.totalPages })
    } catch (error) { this.fail(error) }
  },
  findItems(e) { this.setData({ itemKeyword: e.detail.value, itemPage: 0 }, () => this.loadItems()) },
  switchPending(e) { this.setData({ itemPending: e.detail.value, itemPage: 0 }, () => this.loadItems()) },
  moveItems(e) {
    const itemPage = this.data.itemPage + Number(e.currentTarget.dataset.delta)
    if (itemPage >= 0 && itemPage < this.data.itemTotal) this.setData({ itemPage }, () => this.loadItems())
  },
  startCamera() { this.setData({ scanning: true, scanned: null, error: '' }) },
  closeCamera() { this.setData({ scanning: false, scanned: null }); this.token = '' },
  cameraError() { this.setData({ error: '无法使用相机，请检查微信相机权限' }) },
  async scanned(e) {
    if (!this.data.scanning || this.data.busy || this.data.scanned) return
    const token = e.detail.result
    if (!token || (this.lastToken === token && Date.now() - this.lastAt < 2200)) return
    this.lastToken = token
    this.lastAt = Date.now()
    this.setData({ busy: true, error: '' })
    try {
      const result = await api.post(endpoint + '/' + this.data.group.id + '/scan', { qrToken: token })
      if (this.data.scanning) {
        this.token = token
        this.setData({ scanned: result, result: 0, remark: '' })
      }
    } catch (error) { this.fail(error) }
    finally { this.setData({ busy: false }) }
  },
  selectResult(e) { this.setData({ result: Number(e.detail.value) }) },
  writeRemark(e) { this.setData({ remark: e.detail.value }) },
  async saveScan() {
    const state = this.data
    if (await this.act('observations', { qrToken: this.token, result: resultCodes[state.result], remark: state.remark })) {
      this.lastAt = Date.now()
      this.setData({ scanned: null, remark: '' })
    }
  },
  async missing(e) {
    const assetId = e.currentTarget.dataset.id
    const answer = await wx.showModal({ title: '登记未找到', editable: true, placeholderText: '请输入原因' })
    if (answer.confirm && answer.content?.trim()) await this.act('observations', { assetId, result: 'MISSING', remark: answer.content })
  },
  claim() { return this.act('claim', {}) },
  async submit() {
    const result = await wx.showModal({ title: '提交复核', content: '提交后本轮记录会锁定，等待资产审核员复核。' })
    if (result.confirm && await this.act('submit', {})) wx.showToast({ title: '已提交复核' })
  },
  async act(action, payload) {
    if (this.data.busy) return false
    this.setData({ busy: true, error: '' })
    try {
      await api.post(endpoint + '/' + this.data.group.id + '/' + action, payload)
      const group = await api.get(endpoint + '/' + this.data.group.id)
      this.setData({ group: { ...group, statusLabel: states[group.status] }, editable: ['COUNTING', 'RECOUNT'].includes(group.status) })
      await this.loadGroups()
      await this.loadItems()
      return true
    } catch (error) { this.fail(error); return false }
    finally { this.setData({ busy: false }) }
  },
  fail(error) { this.setData({ error: error.message || '操作失败，请重试' }) },
})
