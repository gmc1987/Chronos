import { http } from '../../../api/http'

const query = params => '?' + new URLSearchParams(Object.entries(params).filter(([, value]) => value != null))
const checkin = '/admin/education/admissions/checkin'
const publicCheckin = '/public/education/admission-checkin'
const clearance = '/admin/education/academic-lifecycle/graduation-audits/clearance'
const studentServices = '/admin/education/student-services'

export const loadCheckins = params => http.get(checkin + query(params))
export const startCheckin = id => http.post(`${checkin}/${id}/start`)
export const startCheckinBatch = body => http.post(checkin + '/batch', body)
export const retryCheckinBatch = body => http.post(checkin + '/retry', body)
export const requestCheckinDocuments = (id, note) => http.post(`${checkin}/${id}/request-documents`, { note })
export const checkinDocuments = id => http.get(`${checkin}/${id}/documents`)
export const downloadCheckinDocument = (id, fileId) => http.download(`${checkin}/${id}/documents/${fileId}`)
export const approveCheckin = id => http.post(`${checkin}/${id}/approve`)
export const completeCheckin = (id, classId) => http.post(`${checkin}/${id}/complete`, { classId })
export const checkinInstructions = token => http.post(publicCheckin + '/instructions', { token })
export const submitCheckinDocument = (token, file) => {
  const data = new FormData()
  data.append('token', token)
  data.append('file', file)
  return http.upload(publicCheckin + '/document', data)
}

export const loadClearance = params => http.get(clearance + query(params))
export const startClearance = (schoolId, qualificationId) => http.post(clearance, { schoolId, qualificationId })
export const clearanceItems = id => http.get(`${clearance}/${id}/items`)
export const clearanceRules = schoolId => http.get(clearance + '/rules' + query({ schoolId }))
export const clearanceDepartments = schoolId => http.get(clearance + '/departments' + query({ schoolId }))
export const saveClearanceRule = (schoolId, data) => http.post(clearance + '/rules' + query({ schoolId }), data)
export const verifyClearanceItem = (id, item, data) => http.post(`${clearance}/${id}/items/${item}/verify`, data)
export const completeClearance = id => http.post(`${clearance}/${id}/complete`)

export const loadStudentServices = params => http.get(studentServices + query(params))
export const studentServiceOptions = params => http.get(studentServices + '/options' + query(params))
export const studentDestinationSummary = params => http.get(studentServices + '/destination-summary' + query(params))
export const submitStudentService = data => http.post(studentServices, data)
export const reviewStudentService = (id, data) => http.post(`${studentServices}/${id}/review`, data)
export const issueStudentService = (id, data) => http.post(`${studentServices}/${id}/issue`, data)
