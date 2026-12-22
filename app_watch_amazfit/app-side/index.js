import { BaseSideService, settingsLib } from '@zeppos/zml/base-side'

import { DEFAULT_HOST } from '../utils/config'

function baseUrl() {
  const host = (settingsLib.getItem('host') || DEFAULT_HOST).trim()
  return /^https?:\/\//.test(host) ? host : `http://${host}`
}

// The Zepp app runs this on the phone. It is the only part that can reach the Android app, so the watch
// asks it, and it fetches from the local server of the Android app.
async function get(path) {
  const res = await fetch({ url: `${baseUrl()}${path}`, method: 'GET' })
  const body = res.body
  return typeof body === 'string' ? JSON.parse(body) : body
}

AppSideService(
  BaseSideService({
    onInit() {},
    onRequest(req, res) {
      const path = req.method === 'GET_MAP' ? '/map' : req.method === 'GET_STATE' ? '/state' : null
      if (!path) return res('unknown method')
      get(path)
        .then((result) => res(null, { result }))
        .catch((e) => res(null, { result: { st: 'offline', error: String(e && e.message ? e.message : e) } }))
    },
    onRun() {},
    onDestroy() {}
  })
)
