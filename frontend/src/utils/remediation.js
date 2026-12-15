export function buildRemediationLocation(type, projectId, subjectCode) {
  if (type === '科目调剂') {
    return {
      path: '/budgets/adjustments',
      query: { tab: '科目调剂', projectId, toSubjectCode: subjectCode }
    }
  }
  return {
    path: '/budgets/adjustments',
    query: { tab: '预算变更', projectId, subjectCode }
  }
}
