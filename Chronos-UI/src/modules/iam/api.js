import { dictionaryOptions as publicDictionaryOptions } from '../../api/admin'
import { http } from '../../api/http'
import { industryContext } from '../../industries/core'

export {
  listUsers, userDetail, createUser, updateUser, deleteUser, userByEmployee, unlockUser, forceLogoutUser, resetUserPassword, listRoles, createRole, updateRole, roleDetail, deleteRole,
  listMenus, menuTree, createMenu, updateMenu, deleteMenu, permissions, createPermission, updatePermission, deletePermission,
  orgList, orgDetail, createOrg, updateOrg, deleteOrg, orgImpact,
  organizationUnits, saveOrganizationUnit, deleteOrganizationUnit,
  positions, savePosition, deletePosition, jobTitles, saveJobTitle, deleteJobTitle,
  jobLevels, saveJobLevel, deleteJobLevel,
  employees, saveEmployee, deleteEmployee, employeeAssignments, saveEmployeeAssignment, deleteEmployeeAssignment, downloadDirectoryImportTemplate, importDirectoryData, listBusinessNumberRules, saveBusinessNumberRule,
  dictTree, dictListByCode, createDict, updateDict, deleteDict,
  auditLogs, exportAuditLogs,
  customerList, customerDetail, createCustomer, updateCustomer, deleteCustomer,
} from '../../api/admin'

const cateringTemplateOptions = {
  IAM_ORGANIZATION_TYPE: 'organizationTypes',
  IAM_DEPARTMENT_TYPE: 'departmentTypes',
  IAM_POSITION_CATEGORY: 'positionCategories',
}
export const dictionaryOptions = async (dictCode) => {
  if (industryContext.code !== 'CATERING') return publicDictionaryOptions(dictCode)
  const response = await http.get(`/admin/dicts/options?${new URLSearchParams({ dictCode })}`)
  const preset = cateringTemplateOptions[dictCode]
  if (!preset || response.data?.length) return response
  return {
    ...response,
    data: (industryContext[preset] || []).map(({ code, name }) => ({ dictValue: code, dictName: name, status: 1 })),
  }
}
