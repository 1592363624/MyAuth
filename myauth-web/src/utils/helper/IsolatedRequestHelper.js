/**
 * 配置云 / 配置桶等独立鉴权模块的请求封装。
 *
 * axios 的方法签名不同：
 * - get / delete：axios.get(url, config)
 * - post / put / patch：axios.post(url, data, config)
 *
 * 不能把 { headers, data } 整体作为第二个参数传给 post / put，
 * 否则 data 会被当成请求体、config.headers 会丢失（导致 token 未携带、服务端返回 401）。
 *
 * @param {Function} $http axios 实例
 * @param {String} basePath 统一前缀，如 /myauth
 * @param {Function} headersProvider 返回每次请求需要携带的请求头
 * @returns {Function} request(method, url, options)
 */
export function createIsolatedRequest ($http, basePath, headersProvider) {
  return function request (method, url, options) {
    const opts = options || {}
    const config = Object.assign({}, opts, {
      headers: Object.assign({}, headersProvider() || {}, opts.headers || {})
    })
    const data = config.data
    delete config.data
    const verb = String(method || 'get').toLowerCase()
    const target = basePath + url
    if (verb === 'post' || verb === 'put' || verb === 'patch') {
      return $http[verb](target, data, config)
    }
    return $http[verb](target, config)
  }
}

export default createIsolatedRequest
