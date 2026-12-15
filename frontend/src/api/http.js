import axios from 'axios'
import { ElMessage } from 'element-plus'
import { useUserStore } from '../stores/user'

const http = axios.create({
  baseURL: '/api',
  timeout: 15000
})

http.interceptors.request.use((config) => {
  const token = localStorage.getItem('rd_token')
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

async function resolveErrorMessage(error) {
  const data = error.response?.data
  if (data instanceof Blob) {
    try {
      const parsed = JSON.parse(await data.text())
      if (parsed?.message) {
        return parsed.message
      }
    } catch (parseError) {
      // 非 JSON 错误体时回退通用文案
    }
  }
  return data?.message || '请求失败，请稍后重试'
}

http.interceptors.response.use(
  (response) => response,
  async (error) => {
    const status = error.response?.status
    const message = await resolveErrorMessage(error)
    if (status === 401) {
      const store = useUserStore()
      store.clear()
      if (window.location.pathname !== '/login') {
        window.location.href = '/login'
      }
    } else {
      ElMessage({ message, type: 'error', duration: 4000, showClose: true })
    }
    return Promise.reject(error)
  }
)

export default http
