import http from './http'

export function getBalanceHardBlock() {
  return http.get('/configs/balance-hard-block')
}

export function updateBalanceHardBlock(enabled) {
  return http.put('/configs/balance-hard-block', { enabled })
}
