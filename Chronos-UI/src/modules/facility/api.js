import { createHttp, http } from '../../api/http'

const inlineAnalysisHttp = createHttp({ showErrorToast: false })

const qs = params => new URLSearchParams(Object.entries(params || {})
  .filter(([, value]) => value !== '' && value !== null && value !== undefined)).toString()

export const repairOrders = params => http.get(`/admin/facility/repair-orders?${qs(params)}`)
export const repairOrderDetail = id => http.get(`/admin/facility/repair-orders/${id}`)
export const dispatchRepairOrder = (id, payload) => http.post(`/admin/facility/repair-orders/${id}/dispatch`, payload)
export const autoDispatchRepairOrder = id => http.post(`/admin/facility/repair-orders/${id}/auto-dispatch`)
export const cancelRepairOrder = (id, remark) => http.post(`/admin/facility/repair-orders/${id}/cancel`, { remark })

export const technicians = params => http.get(`/admin/facility/technicians?${qs(params)}`)
export const facilityOrganizationOptions = () => http.get('/admin/facility/organization-options')
export const createTechnician = payload => http.post('/admin/facility/technicians', payload)
export const updateTechnician = (id, payload) => http.put(`/admin/facility/technicians/${id}`, payload)

export const materials = params => http.get(`/admin/facility/materials?${qs(params)}`)
export const createMaterial = payload => http.post('/admin/facility/materials', payload)
export const updateMaterial = (id, payload) => http.put(`/admin/facility/materials/${id}`, payload)
export const restockMaterial = (id, payload) => http.post(`/admin/facility/materials/${id}/restock`, payload)

export const materialRequests = params => http.get(`/admin/facility/material-requests?${qs(params)}`)
export const reviewMaterialRequest = (id, payload) => http.post(`/admin/facility/material-requests/${id}/review`, payload)
export const issueMaterialRequest = id => http.post(`/admin/facility/material-requests/${id}/issue`)
export const maintenanceLedger = params => http.get(`/admin/facility/ledger?${qs(params)}`)

export const facilityAssets = organizationId => http.get(`/admin/facility/governance/assets?${qs({ organizationId })}`)
export const createFacilityAsset = payload => http.post('/admin/facility/governance/assets', payload)
export const updateFacilityAsset = (id, payload) => http.put(`/admin/facility/governance/assets/${id}`, payload)
export const preventivePlans = organizationId => http.get(`/admin/facility/governance/preventive-plans?${qs({ organizationId })}`)
export const createPreventivePlan = payload => http.post('/admin/facility/governance/preventive-plans', payload)
export const completePreventivePlan = (id, note) => http.post(`/admin/facility/governance/preventive-plans/${id}/complete`, { note })
export const inventoryTransactions = organizationId => http.get(`/admin/facility/governance/inventory-transactions?${qs({ organizationId })}`)
export const adjustInventory = payload => http.post('/admin/facility/governance/inventory-transactions', payload)
export const facilitySafetyIncidents = organizationId => http.get(`/admin/facility/governance/safety-incidents?${qs({ organizationId })}`)
export const reportFacilitySafetyIncident = payload => http.post('/admin/facility/governance/safety-incidents', payload)
export const closeFacilitySafetyIncident = (id, note) => http.post(`/admin/facility/governance/safety-incidents/${id}/close`, { note })

export const myRepairOrders = params => http.get(`/portal/facility/repair-orders?${qs(params)}`)
export const myRepairOrderDetail = id => http.get(`/portal/facility/repair-orders/${id}`)
export const repairOrganizations = () => http.get('/portal/facility/repair-organizations')
export const createRepairOrder = payload => http.post('/portal/facility/repair-orders', payload)
export const closeRepairOrder = (id, payload) => http.post(`/portal/facility/repair-orders/${id}/close`, payload)
export const cancelMyRepairOrder = (id, remark) => http.post(`/portal/facility/repair-orders/${id}/cancel`, { remark })
export const assignedRepairOrders = params => http.get(`/portal/facility/assigned-repair-orders?${qs(params)}`)
export const acceptRepairOrder = id => http.post(`/portal/facility/assigned-repair-orders/${id}/accept`)
export const startRepairOrder = id => http.post(`/portal/facility/assigned-repair-orders/${id}/start`)
export const completeRepairOrder = (id, note) => http.post(`/portal/facility/assigned-repair-orders/${id}/complete`, { note })
export const availableMaterials = params => http.get(`/portal/facility/materials?${qs(params)}`)
export const requestRepairMaterials = payload => http.post('/portal/facility/material-requests', payload)

const assetLifecycle = '/admin/facility/asset-lifecycle'
export const assetLifecycleRequests = params => http.get(`${assetLifecycle}?${qs(params)}`)
export const assetLifecycleDetail = id => http.get(`${assetLifecycle}/${id}`)
export const submitAssetLifecycleRequest = payload => http.post(assetLifecycle, payload)
export const previewAssetAcquisitionImport = (organizationId, file) => {
  const body = new FormData()
  body.append('organizationId', organizationId)
  body.append('file', file)
  return http.upload(`${assetLifecycle}/imports/preview`, body)
}

const governance = '/admin/facility/governance'
export const facilityAssetPage = params => http.get(`${governance}/assets/page?${qs(params)}`)
export const facilityAssetExport = params => http.download(`${governance}/assets/export?${qs(params)}`)
export const changeFacilityAssetStatus = (organizationId, payload) =>
  http.post(`${governance}/assets/batch-status?${qs({ organizationId })}`, payload)
export const deleteFacilityAssets = (organizationId, ids) =>
  http.post(`${governance}/assets/batch-delete?${qs({ organizationId })}`, { ids })
export const printFacilityAssetCards = (organizationId, ids) =>
  http.post(`${governance}/assets/print-cards?${qs({ organizationId })}`, { ids })
export const preventivePlanPage = params => http.get(`${governance}/preventive-plans/page?${qs(params)}`)
export const inventoryTransactionPage = params => http.get(`${governance}/inventory-transactions/page?${qs(params)}`)
export const safetyIncidentPage = params => http.get(`${governance}/safety-incidents/page?${qs(params)}`)
export const assetLifecyclePage = params => http.get(`${assetLifecycle}/page?${qs(params)}`)

export const assetDirectoryOptions = params => http.get(`${governance}/assets/directory-options?${qs(params)}`)
export const editAssetWithImage = (id, asset, image) => {
  const body = new FormData()
  body.append('asset', new Blob([JSON.stringify(asset)], { type: 'application/json' }))
  body.append('image', image)
  return http.upload(`${governance}/assets/${id}/edit`, body)
}
export const assetImagePath = (id, imageId) => `${governance}/assets/${id}/image?${qs({ imageId })}`
export const acquisitionImagePath = (requestId, fileId) => `${assetLifecycle}/${requestId}/images/${fileId}`
export const loadAssetImage = path => http.download(path)

const adminStocktake = '/admin/facility/asset-stocktakes'
const portalStocktake = '/portal/facility/asset-stocktakes'
export const assetStocktakes = params => http.get(`${adminStocktake}?${qs(params)}`)
export const publishAssetStocktake = payload => http.post(adminStocktake, payload)
export const assetStocktakeGroups = (id, params) => http.get(`${adminStocktake}/${id}/groups?${qs(params)}`)
export const assetStocktakeItems = (id, params) => http.get(`${adminStocktake}/groups/${id}/items?${qs(params)}`)
export const stocktakeReview = id => http.get(`${portalStocktake}/reviews/${id}`)
export const stocktakeReviewItems = (id, params) => http.get(`${portalStocktake}/reviews/${id}/items?${qs(params)}`)
export const myStocktakeGroups = params => http.get(`${portalStocktake}/groups?${qs(params)}`)
export const myStocktakeItems = (id, params) => http.get(`${portalStocktake}/groups/${id}/items?${qs(params)}`)
export const stocktakeAction = (id, action, payload) => http.post(`${portalStocktake}/groups/${id}/${action}`, payload)
export const myStocktakeGroup = id => http.get(`${portalStocktake}/groups/${id}`)

const adminAssetMaintenance = '/admin/facility/asset-maintenance'
const portalAssetMaintenance = '/portal/facility/asset-maintenance'
const portalAssetIssues = '/portal/facility/asset-issues'
const maintenanceRoot = management => management ? adminAssetMaintenance : portalAssetMaintenance
export const assetMaintenanceOrders = (management, params) => http.get(`${maintenanceRoot(management)}?${qs(params)}`)
export const createAssetMaintenance = payload => http.post(adminAssetMaintenance, payload)
export const assetMaintenanceDetail = (management, id) => http.get(`${maintenanceRoot(management)}/${id}`)
export const assetMaintenanceHistory = (management, id, params) => http.get(`${maintenanceRoot(management)}/${id}/history?${qs(params)}`)
export const assetMaintenancePhoto = (management, id, fileId) => `${maintenanceRoot(management)}/${id}/photos/${fileId}`
export const assetMaintenanceAction = (management, id, action, payload) => http.post(`${maintenanceRoot(management)}/${id}/${action}`, payload)
export function submitAssetMaintenancePhoto(id, note, photo) {
  const body = new FormData()
  body.append('note', note)
  body.append('photo', photo)
  return http.upload(`${portalAssetMaintenance}/${id}/finish`, body)
}
export const assetIssueAction = (id, action) => http.post(`/admin/facility/asset-lifecycle/${id}/${action}`)
export const myAssetIssues = params => http.get(`${portalAssetIssues}?${qs(params)}`)
export const receiveAssetIssue = id => http.post(`${portalAssetIssues}/${id}/receipt`)

const assetDifferenceRoot = '/admin/facility/asset-stocktake-differences'
export const assetStocktakeDifferences = params => http.get(`${assetDifferenceRoot}?${qs(params)}`)
export const assetStocktakeDifference = id => http.get(`${assetDifferenceRoot}/${id}`)
export const assetDifferenceHistory = (id, params) => http.get(`${assetDifferenceRoot}/${id}/history?${qs(params)}`)
export const assetDifferenceAction = (id, action, payload) => http.post(`${assetDifferenceRoot}/${id}/${action}`, payload)

export const assetStatistics = params => http.get(`/admin/facility/asset-statistics?${qs(params)}`)
export const exportAssetStatistics = params => http.download(`/admin/facility/asset-statistics/export?${qs(params)}`)
export const analyzeAssets = payload => inlineAnalysisHttp.post('/admin/facility/asset-statistics/analyze', payload)
export const listAssetAnalysisPage = payload => http.post('/admin/facility/asset-statistics/analyze/page', payload)
export const drillAssetStatistics = payload => http.post('/admin/facility/asset-statistics/drill', payload)
export const listAssetStatisticsDetails = payload => http.post('/admin/facility/asset-statistics/drill/details', payload)

export function submitMobileAssetIntake(fields, photo) {
  const body = new FormData()
  Object.entries(fields).forEach(([key, value]) => body.append(key, value))
  body.append('file', photo)
  return http.upload('/portal/facility/asset-intake', body)
}
