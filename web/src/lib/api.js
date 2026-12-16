// The access token lives in memory only: a page reload loses it and refresh brings it back
// through the HttpOnly cookie, which JavaScript can never read.
let accessToken = null
let refreshing = null

export function setAccessToken(token) {
  accessToken = token
}

export function getAccessToken() {
  return accessToken
}

export class ApiError extends Error {
  constructor(status, code, message) {
    super(message)
    this.status = status
    this.code = code
  }
}

function send(path, { method = 'GET', body, auth = true } = {}) {
  const headers = {}
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  if (auth && accessToken) headers.Authorization = `Bearer ${accessToken}`
  return fetch(`/api/v1${path}`, {
    method,
    headers,
    body: body !== undefined ? JSON.stringify(body) : undefined,
    credentials: 'same-origin',
  })
}

/** One refresh at a time, even if several requests fail together. */
export function refreshSession() {
  if (!refreshing) {
    refreshing = send('/auth/refresh', { method: 'POST', auth: false })
      .then(async (r) => {
        if (!r.ok) return false
        const data = await r.json()
        accessToken = data.accessToken
        return true
      })
      .catch(() => false)
      .finally(() => {
        refreshing = null
      })
  }
  return refreshing
}

export async function api(path, options = {}) {
  let r = await send(path, options)
  if (r.status === 401 && options.auth !== false && (await refreshSession())) {
    r = await send(path, options)
  }
  const text = await r.text()
  let data = null
  try {
    data = text ? JSON.parse(text) : null
  } catch {
    data = null
  }
  if (!r.ok) {
    throw new ApiError(r.status, data?.error ?? 'UNKNOWN', data?.message ?? 'Erreur inattendue')
  }
  return data
}