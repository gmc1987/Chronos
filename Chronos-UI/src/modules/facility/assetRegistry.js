export const assetDictionaries = {
  category: 'FACILITY_ASSET_TYPE',
  status: 'FACILITY_ASSET_STATUS',
  source: 'FACILITY_ASSET_SOURCE',
}

export const assetStatusValues = ['IN_SERVICE', 'OUT_OF_SERVICE', 'UNDER_REPAIR', 'RETIRED']

export const assetFields = [
  { key: 'assetCode', label: '资产编号', size: 64, required: true },
  { key: 'assetName', label: '资产名称', size: 200, required: true },
  { key: 'category', label: '资产类型', required: true },
  { key: 'status', label: '资产状态', required: true },
  { key: 'source', label: '资产来源', required: true },
  { key: 'serialNumber', label: '序列号', size: 128 },
  { key: 'location', label: '存放地点', size: 300, required: true },
  { key: 'purchaseDate', label: '采购日期', type: 'date' },
  { key: 'warrantyExpiry', label: '质保到期', type: 'date' },
]

export const assetDetailFields = [
  { key: 'locationRemark', label: '位置备注', size: 300 },
  { key: 'legacySourceId', label: '原系统 ID', size: 64 },
  { key: 'departmentName', label: '所属部门', size: 200 },
  { key: 'custodianName', label: '责任人', size: 128 },
  { key: 'custodianPosition', label: '职位', size: 128 },
  { key: 'brand', label: '品牌', size: 128 },
  { key: 'modelName', label: '型号', size: 128 },
  { key: 'specification', label: '规格', size: 300 },
  { key: 'assetValue', label: '资产价值', size: 17 },
  { key: 'warrantyYears', label: '质保年限', type: 'number', precision: 0, max: 2147483647 },
  { key: 'retirementYears', label: '报废年限', type: 'number', precision: 0, max: 2147483647 },
  { key: 'legacyUpdatedAt', label: '原系统最后操作时间', type: 'datetime' },
  { key: 'remark', label: '备注', size: 1000, type: 'textarea' },
]

export function newAssetRegistryForm() {
  return {
    category: '',
    status: 'IN_SERVICE',
    source: 'UNKNOWN',
    details: {},
  }
}

export function assetLocationLabel(asset) {
  if (asset.details?.venueId) return asset.venuePath || asset.location
  return asset.location ? `${asset.location}（地点待确认）` : '地点待确认'
}

export function assetDictionaryLabel(dictionary, key, value) {
  return dictionary[key]?.find(item => item.dictValue === value)?.dictName || value || '—'
}

export async function loadAssetDictionaries() {
  const { dictionaryOptions } = await import('../../api/admin')
  const entries = await Promise.all(Object.entries(assetDictionaries).map(async ([key, code]) => {
    const { data } = await dictionaryOptions(code)
    return [key, key === 'status' ? data.filter(item => assetStatusValues.includes(item.dictValue)) : data]
  }))
  return Object.fromEntries(entries)
}

export const stocktakeResultLabels = { PENDING: '未盘点', IN_USE: '在用', DAMAGED: '损坏', OTHER: '其他', MISSING: '未找到' }
