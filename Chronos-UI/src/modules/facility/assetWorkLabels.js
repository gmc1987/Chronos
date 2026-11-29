export const maintenanceStates = {
  OPEN: '待派单', ASSIGNED: '待开工', IN_PROGRESS: '维保中',
  AWAITING_ACCEPTANCE: '待验收', COMPLETED: '已完成', CANCELLED: '已取消',
}
export const maintenanceActions = {
  CREATE: '建单', DISPATCH: '派单', START: '开工', FINISH: '提交完工', ACCEPT: '验收通过', REWORK: '退回返工', CANCEL: '取消',
}
export const assetWorkTime = value => value ? new Date(value).toLocaleString('zh-CN', { hour12: false }) : '—'
