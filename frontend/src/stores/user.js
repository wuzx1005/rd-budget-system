import { defineStore } from 'pinia'

function readUser() {
  try {
    return JSON.parse(localStorage.getItem('rd_user') || 'null')
  } catch (error) {
    return null
  }
}

export const useUserStore = defineStore('user', {
  state: () => ({
    token: localStorage.getItem('rd_token') || '',
    user: readUser()
  }),
  getters: {
    isLoggedIn: (state) => Boolean(state.token),
    roleCode: (state) => state.user?.roleCode || '',
    displayName: (state) => state.user?.displayName || ''
  },
  actions: {
    setSession(token, user) {
      this.token = token
      this.user = user
      localStorage.setItem('rd_token', token)
      localStorage.setItem('rd_user', JSON.stringify(user))
    },
    clear() {
      this.token = ''
      this.user = null
      localStorage.removeItem('rd_token')
      localStorage.removeItem('rd_user')
    }
  }
})
