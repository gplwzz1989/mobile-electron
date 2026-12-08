;(function () {
  'use strict'
  const version = '0.4.72'
  // 发布脚本将各平台独立模块编译到此处，运行时不依赖 Node.js。
  const accountAdapters = (() => {












function object(value                       )             {
  return value !== null && typeof value === 'object' && !Array.isArray(value) ? value : {}
}
function text(value                       )         {
  return typeof value === 'string'
    ? value.trim()
    : typeof value === 'number' && Number.isSafeInteger(value)
      ? String(value)
      : ''
}
// 只读取官方响应中的字符串字段，不执行页面脚本；兼容实体和脚本字符串转义。
function decode(value        )         {
  return value
    .replace(/\\u([a-f0-9]{4})/gi, (_, hex        ) => String.fromCharCode(parseInt(hex, 16)))
    .replace(/\\([\\/"'])/g, '$1')
    .replace(/&quot;/g, '"')
    .replace(/&#39;|&apos;/g, "'")
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&amp;/g, '&')
}
function field(html        , key        )         {
  const match = new RegExp('(?:["\']?' + key + '["\']?)\\s*:\\s*(["\'])((?:\\\\.|(?!\\1)[^\\\\])*)\\1').exec(html)
  return match ? decode(match[2]).trim() : ''
}

class WeiboAccountAdapter                           {
  identity(response           , url         )                         {
    // 与参考客户端一致，只将当前登录用户的 $CONFIG 作为身份来源，拒绝访客资料接口。
    if (typeof response !== 'string') return null
    if (url && (new URL(url).origin !== 'https://weibo.com' || new URL(url).pathname !== '/')) return null
    const configText = /(?:window\.)?\$CONFIG\s*=\s*(\{[\s\S]*?\})\s*;/.exec(response)?.[1]
    if (!configText) return null
    let config
    try {
      config = object(JSON.parse(configText)             )
    } catch {
      return null
    }
    const user = object(config.user)
    const id = text(config.uid) || text(user.idstr) || text(user.id)
    if (
      !/^\d+$/.test(id) ||
      /^0+$/.test(id) ||
      config.islogin === false ||
      config.islogin === 0 ||
      config.islogin === '0'
    )
      return null
    if (text(config.uid) && text(user.idstr || user.id) && text(config.uid) !== text(user.idstr || user.id)) return null
    return {
      platformUserId: id,
      name: text(user.screen_name) || text(config.nick) || text(config.nick_name) || id,
      avatar: text(user.avatar_hd) || text(user.avatar_large) || text(user.profile_image_url)
    }
  }
  expired(response           , status        )          {
    if (status === 401) return true
    const data = object(response)
    return data.islogin === false || object(data.data).islogin === false
  }
}

class WechatAccountAdapter                           {
  identity(response           , url         )                         {
    // 公众号 token 是会话参数，账号唯一身份沿用参考服务的 uin，不能使用 token 或昵称替代。
    if (typeof response !== 'string') return null
    if (
      url &&
      (new URL(url).origin !== 'https://mp.weixin.qq.com' ||
        !['/cgi-bin/home', '/cgi-bin/loginpage', '/'].includes(new URL(url).pathname))
    )
      return null
    const id = field(response, 'uin')
    const token =
      field(response, 'token') ||
      /(?:[?&]|&amp;)token=([0-9a-zA-Z]{3,})/.exec(response)?.[1] ||
      (url ? new URL(url).searchParams.get('token') : '')
    const name = field(response, 'nick_name') || field(response, 'user_name') || id
    if (
      !/^\d{3,}$/.test(id) ||
      /^0+$/.test(id) ||
      typeof token !== 'string' ||
      !/^[0-9a-zA-Z]{3,}$/.test(token) ||
      /^0+$/.test(token)
    )
      return null
    return { platformUserId: id, name, avatar: field(response, 'head_img') }
  }
  expired(response           , status        )          {
    return status === 401 || [200003, 200004].includes(Number(object(object(response).base_resp).ret))
  }
}

class XAccountAdapter                           {
  identity(response           , url         )                         {
    if (!url || typeof response !== 'string') return null
    const page = new URL(url)
    if (page.origin !== 'https://x.com' || page.pathname !== '/home') return null

    // 首页引导数据同时给出当前会话的 UID 和对应用户资料。仅解析 JSON，不执行网页脚本。
    const assignment = /<script\b[^>]*>\s*window\.__INITIAL_STATE__\s*=\s*(?=\{)/i.exec(response)
    if (!assignment) return null
    const start = assignment.index + assignment[0].length
    let depth = 0
    let inString = false
    let escaped = false
    for (let end = start; end < response.length; end++) {
      const char = response[end]
      if (inString) {
        if (escaped) escaped = false
        else if (char === '\\') escaped = true
        else if (char === '"') inString = false
        continue
      }
      if (char === '"') inString = true
      else if (char === '{') depth++
      else if (char === '}' && --depth === 0) {
        try {
          const state = object(JSON.parse(response.slice(start, end + 1))             )
          const session = object(state.session)
          const id = session.user_id
          if (
            session.isLoaded !== true ||
            session.isRestrictedSession === true ||
            typeof id !== 'string' ||
            !/^[1-9]\d{0,19}$/.test(id)
          )
            return null
          const profiles = object(object(object(state.entities).users).entities)
          const profile = object(profiles[id])
          const name = text(profile.name)
          if (profile.id_str !== id || !name) return null
          const avatar = text(profile.profile_image_url_https)
          return { platformUserId: id, name, avatar: /^https:\/\/pbs\.twimg\.com\//.test(avatar) ? avatar : '' }
        } catch {
          return null
        }
      }
    }
    return null
  }

  expired(_response           , status        )          {
    return status === 401
  }
}

class TikTokAccountAdapter                           {
  identity(response           , url         )                         {
    if (url && !/^https:\/\/www\.tiktok\.com\/node-webapp\/api\/common-app-context(?:[?#]|$)/.test(url)) return null
    const result = object(response)
    const user = object(result.user)
    const id = text(user.uid)
    const name = text(user.nickName)
    const avatars = user.avatarUri
    const avatar = Array.isArray(avatars) ? text(avatars[0]) : ''
    if (!/^[1-9]\d{0,19}$/.test(id) || !name) return null
    return { platformUserId: id, name, avatar: /^https:\/\/[^/]*tiktokcdn[^/]*\//.test(avatar) ? avatar : '' }
  }

  expired(response           , status        )          {
    const result = object(response)
    return status === 401 || status === 403 || result.user === null || Number(result.status_code ?? 0) === 8
  }
}

class BilibiliAccountAdapter                           {
  identity(response           , url         )                         {
    // 只采用当前登录会话的官方 nav 接口，不能以访客空间资料或 Cookie 中的 UID 代替身份核验。
    if (url && !/^https:\/\/api\.bilibili\.com\/x\/web-interface\/nav(?:[?#]|$)/.test(url)) return null
    const result = object(response)
    const user = object(result.data)
    const id = text(user.mid)
    const name = text(user.uname)
    if (result.code !== 0 || user.isLogin !== true || !/^[1-9]\d*$/.test(id) || !name) return null
    return { platformUserId: id, name, avatar: text(user.face) }
  }
  expired(response           , status        )          {
    const result = object(response)
    return status === 401 || result.code === -101 || (result.code === 0 && object(result.data).isLogin === false)
  }
}

class BaijiahaoAccountAdapter                           {
  identity(response           , url         )                         {
    if (url && !/^https:\/\/baijiahao\.baidu\.com\/builder\/(?:app\/appinfo|rc\/home)(?:[?#]|$)/.test(url)) return null
    const result = object(response)
    const data = object(result.data)
    const user = object(data.user || data)
    const id = text(user.app_id) || text(user.id)
    const name = text(user.name) || text(user.nick_name) || text(user.screen_name)
    let avatar = text(user.avatar) || text(user.avatar_unify)
    if (avatar.startsWith('//')) avatar = 'https:' + avatar
    const errno = Number(result.errno ?? result.code ?? 0)
    if (errno !== 0 || !/^[1-9]\d*$/.test(id) || !name) return null
    return { platformUserId: id, name, avatar }
  }
  expired(response           , status        )          {
    if (status === 401) return true
    const data = object(response)
    const errno = Number(data.errno ?? data.code ?? 0)
    const msg = text(data.errmsg) || text(data.msg)
    return errno === 10001401 || (msg.includes('登录') && !msg.includes('创作者'))
  }
}

class ToutiaohaoAccountAdapter                           {
  identity(response           , url         )                         {
    if (url && !/^https:\/\/mp\.toutiao\.com\/(?:mp\/agw\/media\/get_media_info|user_info)(?:[?#]|$)/.test(url))
      return null
    const result = object(response)
    const data = object(result.data)
    const user = object(data.user || data)
    const id = text(user.id) || text(user.user_id)
    const name = text(user.screen_name) || text(user.name) || text(user.nickname)
    let avatar = text(user.https_avatar_url) || text(user.avatar_url) || text(user.avatar)
    if (avatar.startsWith('//')) avatar = 'https:' + avatar
    const code = Number(result.code ?? 0)
    if (code !== 0 || !/^[1-9]\d*$/.test(id) || !name) return null
    return { platformUserId: id, name, avatar }
  }
  expired(response           , status        )          {
    if (status === 401) return true
    const data = object(response)
    const code = Number(data.code ?? 0)
    const msg = text(data.message) || text(data.msg)
    return code === 100004 || msg.includes('login')
  }
}

class ZhihuAccountAdapter                           {
  identity(response           , url         )                         {
    if (url && !/^https:\/\/www\.zhihu\.com\/api\/v4\/me(?:[?#]|$)/.test(url)) return null
    const result = object(response)
    if (result.error) return null
    const id = text(result.id) || text(result.url_token)
    const name = text(result.name)
    let avatar = text(result.avatar_url)
    if (avatar.startsWith('//')) avatar = 'https:' + avatar
    if (!id || !name) return null
    return { platformUserId: id, name, avatar }
  }
  expired(response           , status        )          {
    if (status === 401) return true
    const data = object(response)
    const error = object(data.error)
    const code = Number(data.code ?? error.code ?? 0)
    const msg = text(data.msg) || text(error.message)
    return code === 100 || msg.includes('TICKET_NOT_EXIST')
  }
}

class QiehaoAccountAdapter                           {
  identity(response           , url         )                         {
    if (
      url &&
      !/^https:\/\/om\.qq\.com\/(?:mindex\/homeInfo|marticle\/creation\/initInfo|article\/ajaxgetuserinfo)(?:[?#]|$)/.test(
        url
      )
    )
      return null
    const result = object(response)
    const data = object(result.data)
    const cpInfo = object(data.cpInfo || data)
    let id =
      text(cpInfo.mediaid) ||
      text(cpInfo.media_id) ||
      text(cpInfo.id) ||
      text(cpInfo.omuin) ||
      text(data.omuin) ||
      text(cpInfo.userid) ||
      text(data.userid)
    const name =
      text(cpInfo.medianame) || text(cpInfo.media_name) || text(cpInfo.nick) || text(cpInfo.name) || text(data.name)
    let avatar = text(cpInfo.header) || text(cpInfo.avatar) || text(cpInfo.head_url) || text(data.avatar)
    if (avatar.startsWith('//')) avatar = 'https:' + avatar
    const code = Number(result.code ?? object(result.response).code ?? 0)
    if (code !== 0 || !name) return null
    if (!id) id = name
    return { platformUserId: id, name, avatar }
  }
  expired(response           , status        )          {
    if (status === 401 || status === 403) return true
    const data = object(response)
    const resp = object(data.response)
    const code = Number(data.code ?? resp.code ?? 0)
    const msg = text(data.msg) || text(resp.msg)
    return code === 1001 || code === 1002 || code === -10403 || msg.includes('login') || msg.includes('未登录')
  }
}

class SouhuhaoAccountAdapter                           {
  identity(response           , url         )                         {
    if (
      url &&
      !/^https:\/\/mp\.sohu\.com\/(?:mpbp\/bp\/account\/listV2|mpfe\/v3\/login\/getUserInfo)(?:[?#]|$)/.test(url)
    )
      return null
    const result = object(response)
    const code = Number(result.code ?? -1)
    if (code !== 2000000 && code !== 0) return null
    const rootData = object(result.data)
    let account             = {}
    if (Array.isArray(rootData.data) && rootData.data.length > 0) {
      const first = object(rootData.data[0]             )
      if (Array.isArray(first.accountInfos) && first.accountInfos.length > 0) {
        account = object(first.accountInfos[0]             )
      }
    }
    if (!account.id && !account.mpId) {
      account = rootData
    }
    const id = text(account.id) || text(account.mpId)
    const name = text(account.nickName) || text(account.name)
    let avatar = text(account.avatar) || text(account.headImg)
    if (avatar.startsWith('//')) avatar = 'https:' + avatar
    if (!id || !name) return null
    return { platformUserId: id, name, avatar }
  }
  expired(response           , status        )          {
    if (status === 401) return true
    const data = object(response)
    const code = Number(data.code ?? 0)
    const msg = text(data.msg) || text(data.message)
    return code === 1211 || (msg.includes('登录') && !msg.includes('创作者'))
  }
}

class WangyihaoAccountAdapter                           {
  identity(response           , url         )                         {
    if (url && !/^https:\/\/mp\.163\.com\/wemedia\/(?:navinfo\.do|user\/getUserInfo\.do)(?:[?#]|$)/.test(url))
      return null
    const result = object(response)
    const data = object(result.data)
    const id = text(data.wemediaId) || text(data.userId) || text(data.id)
    const name = text(data.tname) || text(data.name) || text(data.nickName)
    let avatar = text(data.icon) || text(data.avatar) || text(data.headImg)
    if (avatar.startsWith('//')) avatar = 'https:' + avatar
    const code = Number(result.code ?? -1)
    if ((code !== 1 && code !== 0) || !id || !name) return null
    return { platformUserId: id, name, avatar }
  }
  expired(response           , status        )          {
    if (status === 401) return true
    const data = object(response)
    const code = Number(data.code ?? 0)
    const msg = text(data.msg) || text(data.message)
    return code === 100021 || msg.includes('未登录')
  }
}

class ShipinhaoAccountAdapter                           {
  identity(response           , url         )                         {
    if (
      url &&
      !/^https:\/\/channels\.weixin\.qq\.com\/cgi-bin\/mmfinderassistant-bin\/auth\/auth_data(?:[?#]|$)/.test(url)
    )
      return null
    let result = object(response)
    if (typeof response === 'string') {
      try {
        result = object(JSON.parse(response)             )
      } catch {
        return null
      }
    }
    const errCode = Number(result.errCode ?? result.ret ?? -1)
    if (errCode !== 0) return null
    const data = object(result.data)
    const user = object(data.finderUser || data.user || data)
    let id = text(user.uniqId) || text(user.finderUsername) || text(user.id)
    const name = text(user.nickname) || text(user.nickName) || text(user.name) || id
    let avatar = text(user.headImgUrl) || text(user.avatar) || text(user.head_img)
    if (avatar.startsWith('//')) avatar = 'https:' + avatar
    if (!id || !name) return null
    return { platformUserId: id, name, avatar }
  }
  expired(response           , status        )          {
    if (status === 401) return true
    const data = object(response)
    const code = Number(data.errCode ?? data.ret ?? 0)
    return [300330, 300333, 300334, 300332].includes(code)
  }
}

class KuaishouAccountAdapter                           {
  identity(response           , url         )                         {
    if (
      url &&
      !/^https:\/\/cp\.kuaishou\.com\/(?:creator\/pc\/(?:home\/userInfo|authority\/account\/current)|rest\/(?:v2\/creator\/pc\/authority\/account\/current|cp\/creator\/pc\/home\/userInfo|cp\/works\/v2\/common\/pc\/current\/user))(?:[?#]|$)/.test(
        url
      )
    )
      return null
    let result = object(response)
    if (typeof response === 'string') {
      try {
        result = object(JSON.parse(response)             )
      } catch {
        return null
      }
    }
    const resultCode = Number(result.result ?? -1)
    if (resultCode !== 1) return null
    const data = object(result.data || result)
    const core = object(data.coreUserInfo || data.user || data)
    if (data.logined === false || core.logined === false) return null
    let id = text(core.userId) || text(core.user_id) || text(data.userId) || text(data.user_id) || text(result.userId)
    const name =
      text(core.userName) ||
      text(core.user_name) ||
      text(core.nickname) ||
      text(data.userName) ||
      text(data.nickname) ||
      id
    let avatar =
      text(core.headUrl) ||
      text(data.headUrl) ||
      text(core.userAvatar) ||
      text(core.avatar) ||
      text(data.userAvatar) ||
      text(data.avatar)
    if (avatar.startsWith('//')) avatar = 'https:' + avatar
    if (!id || !name) return null
    return { platformUserId: id, name, avatar }
  }
  expired(response           , status        )          {
    if (status === 401) return true
    let data = object(response)
    if (typeof response === 'string') {
      try {
        data = object(JSON.parse(response)             )
      } catch {
        return false
      }
    }
    const result = Number(data.result ?? 0)
    const inner = object(data.data)
    const msg = text(data.error_msg) || text(data.message)
    return (
      result === 109 ||
      result === -109 ||
      result === 100110000 ||
      data.logined === false ||
      inner.logined === false ||
      Boolean(text(data.loginUrl)) ||
      msg.includes('登录')
    )
  }
}

class XiaohongshuAccountAdapter                           {
  identity(response           , url         )                         {
    if (
      url &&
      !/^https:\/\/(?:creator|edith)\.xiaohongshu\.com\/(?:api\/galaxy\/user\/info|galaxy\/creator\/home\/personal_info)(?:[?#]|$)/.test(
        url
      )
    )
      return null
    let result = object(response)
    if (typeof response === 'string') {
      try {
        result = object(JSON.parse(response)             )
      } catch {
        return null
      }
    }
    const resCode = Number(result.result ?? (result.success === true ? 0 : -1))
    if (resCode !== 0 && result.success !== true) return null
    const data = object(result.data || result)
    const user = object(data.user || data)
    let id = text(user.userId) || text(user.user_id) || text(data.userId) || text(data.user_id)
    const name = text(user.nickname) || text(user.userName) || text(data.nickname) || text(data.userName) || id
    let avatar = text(user.userAvatar) || text(data.userAvatar) || text(user.avatar) || text(user.image) || text(data.avatar) || text(data.image)
    if (avatar.startsWith('//')) avatar = 'https:' + avatar
    if (!id || !name) return null
    return { platformUserId: id, name, avatar }
  }
  expired(response           , status        )          {
    if (status === 401) return true
    const data = object(response)
    const code = Number(data.result ?? 0)
    return code === -100
  }
}

class XiaohongshuhomeAccountAdapter                           {
  identity(response           , url         )                         {
    if (url && !/^https:\/\/edith\.xiaohongshu\.com\/api\/sns\/web\/v2\/user\/me(?:[?#]|$)/.test(url)) return null
    let result = object(response)
    if (typeof response === 'string') {
      try {
        result = object(JSON.parse(response)             )
      } catch {
        return null
      }
    }
    if (Number(result.code ?? result.result) !== 0 || result.success === false) return null
    const data = object(result.data)
    const id = text(data.user_id) || text(data.userId)
    const name = text(data.nickname) || text(data.userName) || id
    let avatar = text(data.images) || text(data.imageb) || text(data.userAvatar)
    if (avatar.startsWith('//')) avatar = 'https:' + avatar
    return id && name && data.guest !== true ? { platformUserId: id, name, avatar } : null
  }
  expired(response           , status        )          {
    if (status === 401) return true
    const data = object(response)
    return Number(data.code ?? data.result) === -100
  }
}

class DouyinAccountAdapter                           {
  hasPublishCredentials(storage           )          {
    const values = object(object(storage)['https://creator.douyin.com'])
    const read = (key        )             => {
      const raw = text(values[key])
      if (!raw) return {}
      try {
        const entry = object(JSON.parse(raw.startsWith('%') ? decodeURIComponent(raw) : raw)             )
        return typeof entry.data === 'string'
          ? object(JSON.parse(entry.data)             )
          : entry.data === undefined
            ? entry
            : object(entry.data)
      } catch {
        return {}
      }
    }
    return ['_new', ''].some((suffix) => {
      const key = read('security-sdk/s_sdk_crypt_sdk' + suffix)
      const ticket = read('security-sdk/s_sdk_sign_data_key/web_protect' + suffix)
      return Boolean(text(key.ec_privateKey) && text(ticket.ticket) && text(ticket.ts_sign))
    })
  }

  identity(response           , url         )                         {
    if (
      url &&
      !/^https:\/\/creator\.douyin\.com\/(?:web\/api\/media\/user\/info|media\/user\/info)\/?(?:[?#]|$)/.test(url)
    )
      return null
    let result = object(response)
    if (typeof response === 'string') {
      try {
        result = object(JSON.parse(response)             )
      } catch {
        return null
      }
    }
    const statusCode = Number(result.status_code ?? -1)
    if (statusCode !== 0) return null
    const data = object(result.data || result)
    const user = object(result.user || data.user || data)
    let id = text(user.uid) || text(user.user_id)
    const name = text(user.nickname) || text(user.name) || id
    const thumb = object(user.avatar_thumb)
    let avatar = ''
    if (Array.isArray(thumb.url_list) && thumb.url_list.length > 0) {
      avatar = text(thumb.url_list[0]             )
    }
    if (!avatar) avatar = text(user.avatar) || text(user.avatar_url)
    if (avatar.startsWith('//')) avatar = 'https:' + avatar
    if (!id || !name) return null
    return { platformUserId: id, name, avatar }
  }
  expired(response           , status        )          {
    if (status === 401) return true
    const data = object(response)
    const code = Number(data.status_code ?? 0)
    const msg = text(data.status_msg) || text(data.status_ms)
    return code === 8 || code === 1000 || msg.includes('未登录')
  }
}

const accountAdapters                                 = {
  shipinhao: new ShipinhaoAccountAdapter(),
  kuaishou: new KuaishouAccountAdapter(),
  xiaohongshu: new XiaohongshuAccountAdapter(),
  xiaohongshuhome: new XiaohongshuhomeAccountAdapter(),
  douyin: new DouyinAccountAdapter(),
  weibo: new WeiboAccountAdapter(),
  wechat: new WechatAccountAdapter(),
  tiktok: new TikTokAccountAdapter(),
  x: new XAccountAdapter(),
  bilibili: new BilibiliAccountAdapter(),
  baijiahao: new BaijiahaoAccountAdapter(),
  toutiaohao: new ToutiaohaoAccountAdapter(),
  zhihu: new ZhihuAccountAdapter(),
  qiehao: new QiehaoAccountAdapter(),
  souhuhao: new SouhuhaoAccountAdapter(),
  wangyihao: new WangyihaoAccountAdapter()
}
; return accountAdapters })()
  const getAccountInfo = (() => {































// 默认直接使用 Node.js 的网络能力；客户端可选传入同一隔离会话的请求实现，以沿用代理与 Cookie 更新。
async function defaultAccountRequest(input                  )                               {
  const response = await fetch(input.url, {
    method: input.method || 'GET',
    headers: input.headers,
    body: input.body,
    signal: input.signal,
    redirect: 'manual'
  })
  if (response.status >= 300 && response.status < 400) {
    return {
      url: new URL(response.headers.get('location') || input.url, input.url).href,
      status: response.status,
      body: ''
    }
  }
  if (Number(response.headers.get('content-length')) > 2 * 1024 * 1024) throw new Error('账号信息响应过大')
  const reader = response.body?.getReader()
  const decoder = new TextDecoder()
  let body = ''
  let size = 0
  if (reader) {
    try {
      while (true) {
        const chunk = await reader.read()
        if (chunk.done) break
        size += chunk.value.byteLength
        if (size > 2 * 1024 * 1024) throw new Error('账号信息响应过大')
        body += decoder.decode(chunk.value, { stream: true })
      }
      body += decoder.decode()
    } finally {
      await reader.cancel().catch(() => {})
    }
  }
  return { url: response.url || input.url, status: response.status, body }
}

async function getAccountInfo(input                  )                             {
  const platform = input.platformKey
  if (platform === 'xiaohongshu' && input.authorizationEntry === 'home' && input.url && new URL(input.url).origin === 'https://www.xiaohongshu.com') {
    const home = await getAccountInfo({ ...input, platformKey: 'xiaohongshuhome', authorizationEntry: undefined })
    return home.ok ? { ok: false, code: 'AUTH_CONTINUE', error: '主页登录已完成，请继续完成创作者中心授权。', navigateTo: 'https://creator.xiaohongshu.com/?source=official' } : home
  }
  const supportedPlatforms = [
    'shipinhao',
    'kuaishou',
    'xiaohongshu',
    'xiaohongshuhome',
    'douyin',
    'tiktok',
    'weibo',
    'wechat',
    'x',
    'bilibili',
    'baijiahao',
    'toutiaohao',
    'zhihu',
    'qiehao',
    'souhuhao',
    'wangyihao'
  ]
  if (!supportedPlatforms.includes(platform))
    return { ok: false, code: 'PLATFORM_UNSUPPORTED', error: '此平台尚未提供账号信息查询。' }
  input.cookies = (input.cookies || []).filter((c) => c && typeof c.name === 'string' && c.name.trim().length > 0)
  if (!Array.isArray(input.cookies) || !input.cookies.length)
    return { ok: false, code: 'SESSION_INCOMPLETE', error: '尚未取得登录信息，请完成平台登录。' }

  const allowedOriginsMap                           = {
    shipinhao: ['https://channels.weixin.qq.com'],
    kuaishou: ['https://cp.kuaishou.com'],
    xiaohongshu: ['https://creator.xiaohongshu.com', 'https://edith.xiaohongshu.com'],
    xiaohongshuhome: ['https://www.xiaohongshu.com', 'https://edith.xiaohongshu.com'],
    douyin: ['https://creator.douyin.com'],
    tiktok: ['https://www.tiktok.com'],
    x: ['https://x.com'],
    bilibili: ['https://api.bilibili.com'],
    weibo: ['https://weibo.com', 'https://e.weibo.com'],
    wechat: ['https://mp.weixin.qq.com'],
    baijiahao: ['https://baijiahao.baidu.com', 'https://passport.baidu.com', 'https://baidu.com'],
    toutiaohao: ['https://mp.toutiao.com', 'https://sso.toutiao.com'],
    zhihu: ['https://www.zhihu.com', 'https://creator.zhihu.com'],
    qiehao: ['https://om.qq.com', 'https://open.tencent.com', 'https://qq.com', 'https://tencent.com'],
    souhuhao: ['https://mp.sohu.com', 'https://v2.sohu.com'],
    wangyihao: ['https://mp.163.com', 'https://reg.163.com']
  }
  const refererMap                         = {
    shipinhao: 'https://channels.weixin.qq.com/platform',
    kuaishou: 'https://cp.kuaishou.com/profile',
    xiaohongshu: 'https://creator.xiaohongshu.com/',
    xiaohongshuhome: 'https://www.xiaohongshu.com/',
    douyin: 'https://creator.douyin.com/creator-micro/home',
    tiktok: 'https://www.tiktok.com/tiktokstudio/content',
    bilibili: 'https://member.bilibili.com/',
    weibo: 'https://weibo.com/',
    wechat: 'https://mp.weixin.qq.com/',
    baijiahao: 'https://baijiahao.baidu.com/',
    toutiaohao: 'https://mp.toutiao.com/profile_v4/graphic/publish',
    zhihu: 'https://www.zhihu.com/creator',
    qiehao: 'https://om.qq.com/main',
    souhuhao: 'https://mp.sohu.com/mpfe/v4/contentManagement/first/page',
    wangyihao: 'https://mp.163.com/subscribe_v3/index.html'
  }

  const allowedOrigins = allowedOriginsMap[platform] || []
  const signal = input.signal ? AbortSignal.any([input.signal, AbortSignal.timeout(15000)]) : AbortSignal.timeout(15000)
  const request = input.request || defaultAccountRequest

  async function read(
    url        ,
    extraHeaders                         ,
    options
  )                               {
    for (let redirects = 0; redirects < 5; redirects++) {
      signal.throwIfAborted()
      const target = new URL(url)
      if (!allowedOrigins.includes(target.origin) || target.username || target.password)
        throw new Error('账号信息来源不匹配')
      const cookie = input.cookies
        .filter((item) => {
          const domain = item.domain?.replace(/^\./, '').toLowerCase()
          const domainCookie = item.domain?.startsWith('.') && item.hostOnly !== true
          const path = item.path || '/'
          return (
            domain &&
            (target.hostname === domain || (domainCookie && target.hostname.endsWith('.' + domain))) &&
            (target.pathname === path || target.pathname.startsWith(path.endsWith('/') ? path : path + '/')) &&
            (item.expirationDate === undefined || item.expirationDate <= 0 || item.expirationDate * 1000 > Date.now())
          )
        })
        .map((item) => `${item.name}=${item.value}`)
        .join('; ')
      const response = await request({
        url: target.href,
        method: options?.method || 'GET',
        body: options?.body,
        headers: {
          Cookie: cookie,
          Referer: refererMap[platform] || allowedOrigins[0] + '/',
          ...(extraHeaders || {})
        },
        signal
      })
      signal.throwIfAborted()
      if (response.body.length > 2 * 1024 * 1024 || !allowedOrigins.includes(new URL(response.url).origin))
        throw new Error('账号信息响应无效')
      if (response.status >= 300 && response.status < 400) {
        url = response.url
        continue
      }
      return response
    }
    throw new Error('账号信息跳转次数过多')
  }

  try {
    if (platform === 'shipinhao') {
      const response = await read(
        'https://channels.weixin.qq.com/cgi-bin/mmfinderassistant-bin/auth/auth_data',
        {
          'Content-Type': 'application/json;charset=UTF-8'
        },
        {
          method: 'POST',
          body: JSON.stringify({
            timestamp: Date.now(),
            _log_finder_uin: '',
            _log_finder_id: '',
            rawKeyBuff: null,
            pluginSessionId: null,
            scene: 7,
            reqScene: 7
          })
        }
      )
      let data            = null
      try {
        data = JSON.parse(response.body)
      } catch {}
      if (
        response.status === 401 ||
        (response.status >= 200 && response.status < 300 && accountAdapters.shipinhao.expired(data, response.status))
      ) {
        return { ok: false, code: 'AUTH_EXPIRED', error: '视频号登录已失效，请重新授权。' }
      }
      const identity =
        response.status >= 200 && response.status < 300 ? accountAdapters.shipinhao.identity(data, response.url) : null
      if (identity) return { ok: true, identity }
    } else if (platform === 'kuaishou') {
      const response = await read(
        'https://cp.kuaishou.com/rest/cp/creator/pc/home/userInfo',
        {
          'Content-Type': 'application/json;charset=UTF-8',
          'X-Requested-With': 'XMLHttpRequest'
        },
        {
          method: 'POST',
          body: '{}'
        }
      )
      let data            = null
      try {
        data = JSON.parse(response.body)
      } catch {}
      if (
        response.status === 401 ||
        (response.status >= 200 && response.status < 300 && accountAdapters.kuaishou.expired(data, response.status))
      ) {
        return { ok: false, code: 'AUTH_EXPIRED', error: '快手登录已失效，请重新授权。' }
      }
      let identity =
        response.status >= 200 && response.status < 300 ? accountAdapters.kuaishou.identity(data, response.url) : null
      if (!identity) {
        const webapiId = input.cookies.find((c) => c.name === 'kuaishou.web.cp.api_ph')?.value || ''
        const authResp = await read(
          'https://cp.kuaishou.com/rest/v2/creator/pc/authority/account/current',
          {
            'Content-Type': 'application/json;charset=UTF-8',
            'X-Requested-With': 'XMLHttpRequest'
          },
          {
            method: 'POST',
            body: JSON.stringify({ 'kuaishou.web.cp.api_ph': webapiId })
          }
        )
        let authData            = null
        try {
          authData = JSON.parse(authResp.body)
        } catch {}
        if (
          authResp.status === 401 ||
          (authResp.status >= 200 && authResp.status < 300 && accountAdapters.kuaishou.expired(authData, authResp.status))
        ) {
          return { ok: false, code: 'AUTH_EXPIRED', error: '快手登录已失效，请重新授权。' }
        }
        identity =
          authResp.status >= 200 && authResp.status < 300
            ? accountAdapters.kuaishou.identity(authData, authResp.url)
            : null
      }
      if (identity) return { ok: true, identity }
    } else if (platform === 'xiaohongshu') {
      const response = await read('https://creator.xiaohongshu.com/api/galaxy/user/info')
      let data            = null
      try {
        data = JSON.parse(response.body)
      } catch {}
      if (
        response.status === 401 ||
        (response.status >= 200 && response.status < 300 && accountAdapters.xiaohongshu.expired(data, response.status))
      ) {
        return { ok: false, code: 'AUTH_EXPIRED', error: '小红书登录已失效，请重新授权。' }
      }
      const identity =
        response.status >= 200 && response.status < 300
          ? accountAdapters.xiaohongshu.identity(data, response.url)
          : null
      if (identity) return { ok: true, identity }
    } else if (platform === 'xiaohongshuhome') {
      const response = await read('https://edith.xiaohongshu.com/api/sns/web/v2/user/me')
      let data            = null
      try {
        data = JSON.parse(response.body)
      } catch {}
      if (accountAdapters.xiaohongshuhome.expired(data, response.status))
        return { ok: false, code: 'AUTH_EXPIRED', error: '小红书主页登录已失效，请重新授权。' }
      const identity =
        response.status >= 200 && response.status < 300
          ? accountAdapters.xiaohongshuhome.identity(data, response.url)
          : null
      if (identity) return { ok: true, identity }
    } else if (platform === 'douyin') {
      let expiredResponses = 0
      for (const endpoint of ['/web/api/media/user/info', '/media/user/info']) {
        const response = await read('https://creator.douyin.com' + endpoint)
        let data            = null
        try {
          data = JSON.parse(response.body)
        } catch {}
        const success = response.status >= 200 && response.status < 300
        const identity = success ? accountAdapters.douyin.identity(data, response.url) : null
        if (identity) return { ok: true, identity }
        if (response.status === 401 || (success && accountAdapters.douyin.expired(data, response.status)))
          expiredResponses++
      }
      if (expiredResponses === 2) return { ok: false, code: 'AUTH_EXPIRED', error: '抖音登录已失效，请重新授权。' }
    }
    if (platform === 'tiktok') {
      const response = await read(
        'https://www.tiktok.com/node-webapp/api/common-app-context?aid=1988&app_name=tiktok_creator_center&device_platform=web_pc',
        {
          Accept: 'application/json, text/plain, */*',
          'agw-js-conv': 'str',
          ...(input.cookies.find((cookie) => cookie.name === 'tt_csrf_token')?.value
            ? { 'tt-csrf-token': input.cookies.find((cookie) => cookie.name === 'tt_csrf_token') .value }
            : {})
        }
      )
      let data            = null
      try {
        data = JSON.parse(response.body)
      } catch {}
      if (accountAdapters.tiktok.expired(data, response.status)) {
        return { ok: false, code: 'AUTH_EXPIRED', error: 'TikTok 登录已失效，请重新授权。' }
      }
      const identity = response.status === 200 ? accountAdapters.tiktok.identity(data, response.url) : null
      if (identity) return { ok: true, identity }
    } else if (platform === 'x') {
      const response = await read('https://x.com/home', { Accept: 'text/html', 'Cache-Control': 'no-cache' })
      const page = new URL(response.url)
      const signedOut =
        response.status === 200 &&
        (page.pathname === '/i/flow/login' ||
          (page.pathname === '/' && /href=["']\/i\/jf\/onboarding\/web\?mode=login(?:&|["'])/.test(response.body)))
      if (accountAdapters.x.expired(response.body, response.status) || signedOut) {
        return { ok: false, code: 'AUTH_EXPIRED', error: 'X 登录已失效，请重新授权。' }
      }
      const identity = response.status === 200 ? accountAdapters.x.identity(response.body, response.url) : null
      if (identity) return { ok: true, identity }
    } else if (platform === 'bilibili') {
      const response = await read('https://api.bilibili.com/x/web-interface/nav')
      let data            = null
      try {
        data = JSON.parse(response.body)
      } catch {}
      if (
        response.status === 401 ||
        (response.status >= 200 && response.status < 300 && accountAdapters.bilibili.expired(data, response.status))
      ) {
        return { ok: false, code: 'AUTH_EXPIRED', error: '哔哩哔哩登录已失效，请重新授权。' }
      }
      const identity =
        response.status >= 200 && response.status < 300 ? accountAdapters.bilibili.identity(data, response.url) : null
      if (identity) return { ok: true, identity }
    } else if (platform === 'wechat') {
      const origin = 'https://mp.weixin.qq.com'
      const originStorage = input.storage?.[origin]
      const storedUrl =
        originStorage && typeof originStorage === 'object'
          ? (originStorage                           ).__url__
          : input.storage?.__url__
      const readToken = (value         )         => {
        if (typeof value !== 'string') return ''
        try {
          const url = new URL(value)
          if (url.origin !== origin || url.pathname !== '/cgi-bin/home' || url.username || url.password) return ''
          const token = url.searchParams.get('token') || ''
          return /^[0-9a-zA-Z]{3,}$/.test(token) ? token : ''
        } catch {
          return ''
        }
      }
      const token = readToken(input.url) || readToken(storedUrl)
      if (token) {
        const homeUrl = `https://mp.weixin.qq.com/cgi-bin/home?t=home/index&lang=zh_CN&token=${token}`
        const homeResp = await read(homeUrl)
        if (homeResp.status >= 200 && homeResp.status < 300) {
          const identity = accountAdapters.wechat.identity(homeResp.body, homeResp.url || homeUrl)
          if (identity) return { ok: true, identity }
        }
      }
      const response = await read('https://mp.weixin.qq.com/cgi-bin/loginpage?url=%2Fcgi-bin%2Fhome')
      if (response.status >= 200 && response.status < 300) {
        const identity = accountAdapters.wechat.identity(response.body, response.url)
        if (identity) return { ok: true, identity }
      }
    } else if (platform === 'weibo') {
      // 与参考能力包一致：先取得当前 Cookie 对应账号，再读取该账号页面；绝不采信当前打开的访客资料页。
      const response = await read('https://weibo.com/')
      const identity =
        response.status >= 200 && response.status < 300
          ? accountAdapters.weibo.identity(response.body, response.url)
          : null
      if (identity) return { ok: true, identity }
      const profile = await read('https://e.weibo.com/v1/eps/native/info')
      if (profile.status >= 200 && profile.status < 300) {
        let data             = {}
        try {
          const parsed            = JSON.parse(profile.body)
          if (parsed !== null && typeof parsed === 'object' && !Array.isArray(parsed)) data = parsed
        } catch {}
        const profileData =
          data.data !== null && typeof data.data === 'object' && !Array.isArray(data.data) ? data.data : {}
        const profileUrl = typeof profileData.profile === 'string' ? profileData.profile : ''
        const userId = /(?:^|\/)u\/(\d+)(?:[/?#]|$)/.exec(profileUrl)?.[1]
        if (userId) {
          const user = await read('https://weibo.com/u/' + userId)
          const current = user.status >= 200 && user.status < 300 ? accountAdapters.weibo.identity(user.body) : null
          if (current?.platformUserId === userId) return { ok: true, identity: current }
        }
      }
    } else if (platform === 'baijiahao') {
      const response = await read('https://baijiahao.baidu.com/builder/app/appinfo')
      let data            = null
      try {
        data = JSON.parse(response.body)
      } catch {}
      if (
        response.status === 401 ||
        (response.status >= 200 && response.status < 300 && accountAdapters.baijiahao.expired(data, response.status))
      ) {
        return { ok: false, code: 'AUTH_EXPIRED', error: '百家号登录已失效，请重新授权。' }
      }
      const identity =
        response.status >= 200 && response.status < 300 ? accountAdapters.baijiahao.identity(data, response.url) : null
      if (identity) return { ok: true, identity }
    } else if (platform === 'toutiaohao') {
      const response = await read('https://mp.toutiao.com/mp/agw/media/get_media_info')
      let data            = null
      try {
        data = JSON.parse(response.body)
      } catch {}
      if (
        response.status === 401 ||
        (response.status >= 200 && response.status < 300 && accountAdapters.toutiaohao.expired(data, response.status))
      ) {
        return { ok: false, code: 'AUTH_EXPIRED', error: '头条号登录已失效，请重新授权。' }
      }
      const identity =
        response.status >= 200 && response.status < 300 ? accountAdapters.toutiaohao.identity(data, response.url) : null
      if (identity) return { ok: true, identity }
    } else if (platform === 'zhihu') {
      const response = await read(
        'https://www.zhihu.com/api/v4/me?include=is_realname,available_message_types,default_notifications_count,follow_notifications_count,vote_thank_notifications_count,messages_count,email,account_status,is_bind_phone,name,is_destroy_waiting'
      )
      let data            = null
      try {
        data = JSON.parse(response.body)
      } catch {}
      if (
        response.status === 401 ||
        (response.status >= 200 && response.status < 300 && accountAdapters.zhihu.expired(data, response.status))
      ) {
        return { ok: false, code: 'AUTH_EXPIRED', error: '知乎登录已失效，请重新授权。' }
      }
      const identity =
        response.status >= 200 && response.status < 300 ? accountAdapters.zhihu.identity(data, response.url) : null
      if (identity) return { ok: true, identity }
    } else if (platform === 'qiehao') {
      let identity                         = null
      let isExpired = false
      try {
        const homeRes = await read('https://om.qq.com/mindex/homeInfo?app=all&relogin=1')
        let homeData            = null
        try {
          homeData = JSON.parse(homeRes.body)
        } catch {}
        if (
          homeRes.status === 401 ||
          (homeRes.status >= 200 && homeRes.status < 300 && accountAdapters.qiehao.expired(homeData, homeRes.status))
        ) {
          isExpired = true
        } else if (homeRes.status >= 200 && homeRes.status < 300) {
          identity = accountAdapters.qiehao.identity(homeData, homeRes.url)
        }
      } catch {}
      if (identity) {
        try {
          const initRes = await read('https://om.qq.com/marticle/creation/initInfo?params=%7B%7D&relogin=1')
          let initData            = null
          try {
            initData = JSON.parse(initRes.body)
          } catch {}
          if (initRes.status >= 200 && initRes.status < 300) {
            const initIdentity = accountAdapters.qiehao.identity(initData, initRes.url)
            if (initIdentity) {
              if (initIdentity.platformUserId && initIdentity.platformUserId !== initIdentity.name) {
                identity.platformUserId = initIdentity.platformUserId
              }
              if (initIdentity.name) identity.name = initIdentity.name
              if (initIdentity.avatar) identity.avatar = initIdentity.avatar
            }
          }
        } catch {}
      }
      if (isExpired && !identity) return { ok: false, code: 'AUTH_EXPIRED', error: '企鹅号登录已失效，请重新授权。' }
      if (identity) {
        const uin = input.cookies
          .find(
            (c) =>
              c.name === 'userid' ||
              c.name === 'omuin' ||
              c.name === 'login_uin' ||
              c.name === 'uin' ||
              c.name === 'srcopenid' ||
              c.name === 'qlogin_uid'
          )
          ?.value?.replace(/^o0*/, '')
        if (uin && (!identity.platformUserId || identity.platformUserId === identity.name)) {
          identity.platformUserId = uin
        }
        return { ok: true, identity }
      }
      return { ok: false, code: 'ACCOUNT_INFO_PENDING', error: '平台尚未确认登录账号，请完成登录后稍候。' }
    } else if (platform === 'souhuhao') {
      const mpCvCookie = input.cookies.find((item) => item.name === 'mp-cv')?.value || ''
      const extra                         = mpCvCookie ? { 'sp-cm': mpCvCookie, 'mp-cv': mpCvCookie } : {}
      const response = await read('https://mp.sohu.com/mpbp/bp/account/listV2', extra)
      let data            = null
      try {
        data = JSON.parse(response.body)
      } catch {}
      if (
        response.status === 401 ||
        (response.status >= 200 && response.status < 300 && accountAdapters.souhuhao.expired(data, response.status))
      ) {
        return { ok: false, code: 'AUTH_EXPIRED', error: '搜狐号登录已失效，请重新授权。' }
      }
      const identity =
        response.status >= 200 && response.status < 300 ? accountAdapters.souhuhao.identity(data, response.url) : null
      if (identity) return { ok: true, identity }
    } else if (platform === 'wangyihao') {
      const response = await read('https://mp.163.com/wemedia/navinfo.do')
      let data            = null
      try {
        data = JSON.parse(response.body)
      } catch {}
      if (
        response.status === 401 ||
        (response.status >= 200 && response.status < 300 && accountAdapters.wangyihao.expired(data, response.status))
      ) {
        return { ok: false, code: 'AUTH_EXPIRED', error: '网易号登录已失效，请重新授权。' }
      }
      const identity =
        response.status >= 200 && response.status < 300 ? accountAdapters.wangyihao.identity(data, response.url) : null
      if (identity) return { ok: true, identity }
    }
    return { ok: false, code: 'ACCOUNT_INFO_PENDING', error: '平台尚未确认登录账号，请完成登录后稍候。' }
  } catch {
    return {
      ok: false,
      code: input.signal?.aborted ? 'CANCELLED' : 'ACCOUNT_INFO_REQUEST_FAILED',
      error: input.signal?.aborted ? '已取消平台授权。' : '账号信息核验暂未完成，请检查平台登录状态和网络。'
    }
  }
}
; return getAccountInfo })()
  const detectors = {"shipinhao":(data => Boolean(data?.finderUser)),"kuaishou":(data => Boolean(data?.coreUserInfo)),"xiaohongshu":(data => Boolean(data?.red_num)),"douyin":(data => data?.status_code === 0 && Boolean(data?.user))}
  const catalog = [{"key":"shipinhao","code":"ShiPinHao","name":"视频号","url":"https://channels.weixin.qq.com/platform","origins":["https://channels.weixin.qq.com"],"responsePath":"/mmfinderassistant-bin/auth/auth_data","settleMs":8000,"storageKeys":[],"accountInfo":true},{"key":"kuaishou","code":"KuaiShou","name":"快手","url":"https://cp.kuaishou.com","origins":["https://cp.kuaishou.com","https://id.kuaishou.com"],"responsePath":"/rest/cp/creator/pc/home/userInfo","storageKeys":[],"responsePaths":["/rest/cp/creator/pc/home/userInfo","/rest/cp/works/v2/common/pc/current/user","/creator/pc/home/userInfo","/creator/pc/authority/account/current"],"accountInfo":true},{"key":"xiaohongshu","code":"XiaoHongShu","name":"小红书","url":"https://creator.xiaohongshu.com","origins":["https://creator.xiaohongshu.com","https://edith.xiaohongshu.com","https://www.xiaohongshu.com"],"authorizationEntries":{"home":{"url":"https://www.xiaohongshu.com","transitionPlatformKey":"xiaohongshuhome","nextUrl":"https://creator.xiaohongshu.com/?source=official"},"creator":{"url":"https://creator.xiaohongshu.com"}},"responsePath":"/galaxy/creator/home/personal_info","storageKeys":["b1","p1","b1b1"],"responsePaths":["/galaxy/creator/home/personal_info","/api/galaxy/user/info"],"identityRequest":"/api/galaxy/user/info","accountInfo":true},{"key":"xiaohongshuhome","code":"XiaoHongShuHome","name":"小红书","hidden":true,"url":"https://www.xiaohongshu.com","origins":["https://www.xiaohongshu.com","https://edith.xiaohongshu.com"],"responsePath":"/api/sns/web/v2/user/me","responsePaths":["/api/sns/web/v2/user/me"],"identityRequest":"https://edith.xiaohongshu.com/api/sns/web/v2/user/me","storageKeys":["b1"],"accountInfo":true},{"key":"douyin","code":"DouYin","name":"抖音","url":"https://creator.douyin.com","origins":["https://creator.douyin.com","https://lf-zt.douyin.com"],"responsePath":"/media/user/info","responsePaths":["/web/api/media/user/info","/media/user/info"],"identityRequest":"/web/api/media/user/info","useObservedIdentity":true,"publishCredentialsUrl":"https://creator.douyin.com/creator-micro/certification","publishCredentialsTimeoutMs":10000,"storageKeys":["security-sdk/s_sdk_cert_key","security-sdk/s_sdk_sign_data_key/token","security-sdk/s_sdk_sign_data_key/token_new","security-sdk/s_sdk_pri_key","security-sdk/s_sdk_sign_data_key/web_protect","security-sdk/s_sdk_sign_data_key/web_protect_new","security-sdk/s_sdk_crypt_sdk","security-sdk/s_sdk_crypt_sdk_new","bd_ticket_guard_pubKey","bd_ticket_guard_tssign"],"accountInfo":true},{"key":"tiktok","code":"TikTok","name":"TikTok","url":"https://www.tiktok.com/tiktokstudio/upload","origins":["https://www.tiktok.com"],"responsePath":"/node-webapp/api/common-app-context","responsePaths":["/node-webapp/api/common-app-context"],"identityRequest":"https://www.tiktok.com/node-webapp/api/common-app-context?aid=1988&app_name=tiktok_creator_center&device_platform=web_pc","settleMs":2000,"storageKeys":[],"accountInfo":true},{"key":"weibo","code":"XinLangWeiBo","name":"新浪微博","url":"https://weibo.com/","origins":["https://weibo.com","https://e.weibo.com"],"responsePath":"/ajax/config/get_config","responsePaths":["/ajax/config/get_config","/config/get_config"],"settleMs":2000,"storageKeys":[],"accountInfo":true},{"key":"wechat","code":"WeiXinGongZhongHao","name":"微信公众号","url":"https://mp.weixin.qq.com/cgi-bin/loginpage?url=%2Fcgi-bin%2Fhome","origins":["https://mp.weixin.qq.com"],"responsePath":"/cgi-bin/bizlogin","responsePaths":["/cgi-bin/bizlogin","/wxamp/cgi/getNavInfo"],"documentPaths":["/cgi-bin/loginpage","/cgi-bin/home"],"identityRequest":"https://mp.weixin.qq.com/cgi-bin/loginpage?url=%2Fcgi-bin%2Fhome","settleMs":6000,"storageKeys":[],"accountInfo":true},{"key":"x","code":"X","name":"X（推特）","url":"https://x.com/home","origins":["https://x.com"],"responsePaths":[],"documentPaths":["/home"],"identityRequest":"https://x.com/home","storageKeys":[],"accountInfo":true},{"key":"bilibili","code":"BiLiBiLi","name":"哔哩哔哩","url":"https://member.bilibili.com/platform/home","origins":["https://member.bilibili.com","https://passport.bilibili.com","https://api.bilibili.com","https://www.bilibili.com"],"responsePath":"/x/passport-login/web/cookie/info","responsePaths":["/x/passport-login/web/cookie/info","/x/web-interface/nav"],"storageKeys":[],"accountInfo":true},{"key":"baijiahao","code":"BaiJiaHao","name":"百家号","url":"https://baijiahao.baidu.com/builder/rc/home","origins":["https://baijiahao.baidu.com","https://passport.baidu.com","https://baidu.com"],"responsePath":"/builder/app/appinfo","responsePaths":["/builder/app/appinfo","/builder/rc/home"],"storageKeys":[],"accountInfo":true,"settleMs":2000},{"key":"toutiaohao","code":"TouTiaoHao","name":"头条号","url":"https://mp.toutiao.com/profile_v4/","origins":["https://mp.toutiao.com","https://sso.toutiao.com"],"responsePath":"/mp/agw/media/get_media_info","responsePaths":["/mp/agw/media/get_media_info","/user_info/"],"storageKeys":[],"accountInfo":true,"settleMs":2000},{"key":"zhihu","code":"ZhiHu","name":"知乎","url":"https://www.zhihu.com/creator","origins":["https://www.zhihu.com","https://creator.zhihu.com"],"responsePath":"/api/v4/me","responsePaths":["/api/v4/me"],"storageKeys":[],"accountInfo":true,"settleMs":2000},{"key":"qiehao","code":"QiEHao","name":"企鹅号","url":"https://om.qq.com/main","origins":["https://om.qq.com","https://open.tencent.com","https://qq.com","https://tencent.com"],"responsePath":"/mindex/homeInfo","responsePaths":["/mindex/homeInfo","/marticle/creation/initInfo","/article/ajaxgetuserinfo"],"storageKeys":[],"accountInfo":true,"settleMs":2000},{"key":"souhuhao","code":"SouHuHao","name":"搜狐号","url":"https://mp.sohu.com/mpfe/v3/main","origins":["https://mp.sohu.com","https://v2.sohu.com"],"responsePath":"/mpbp/bp/account/listV2","responsePaths":["/mpbp/bp/account/listV2","/mpfe/v3/login/getUserInfo"],"storageKeys":[],"accountInfo":true,"settleMs":2000},{"key":"wangyihao","code":"WangYiHao","name":"网易号","url":"https://mp.163.com/index.html","origins":["https://mp.163.com","https://reg.163.com"],"responsePath":"/wemedia/navinfo.do","responsePaths":["/wemedia/navinfo.do","/wemedia/user/getUserInfo.do"],"storageKeys":[],"accountInfo":true,"settleMs":2000}]







// 入口选择只影响授权步骤，账号归属与最终身份核验始终采用统一平台。
class AuthorizationEntryPolicy {
  static resolve                                 (catalog     , key        , entry         )                {
    const platform = catalog.find(item => item.key === (key === 'xiaohongshuhome' ? 'xiaohongshu' : key))
    if (!platform) return undefined
    const selected = entry || (key === 'xiaohongshuhome' ? 'home' : 'creator')
    if (!platform.authorizationEntries) return platform
    const definition = platform.authorizationEntries[selected]
    if (!definition) throw new Error('授权入口无效，请重新选择。')
    return { ...platform, url: definition.url, ...(definition.transitionPlatformKey && definition.nextUrl
      ? { authorizationTransition: { platformKey: definition.transitionPlatformKey, nextUrl: definition.nextUrl } }
      : {}) }
  }
}

  const resolveAuthorizationPlatform = (key, entry) => AuthorizationEntryPolicy.resolve(catalog, key, entry)
  const checkAccountAlive = (() => {/**
 * 账号授权状态真实检测适配器
 * 支持已接入平台的真实网络检测
 * 采用面向对象设计与 BaseResult<number> 标准契约
 * 纯原生 Fetch 跨环境实现：既可在 Node 环境运行，也可在桌面客户端隔离 VM 环境中运行
 */


























class PlatformAccountChecker {
  /**
   * 平台标识归一化映射表（支持常见别名与大小写）
   */
          static          CANONICAL_MAP                         = {
    shipinhao: 'shipinhao',
    channels: 'shipinhao',
    weixinvideo: 'shipinhao',

    douyin: 'douyin',
    tiktok: 'tiktok',

    kuaishou: 'kuaishou',
    ks: 'kuaishou',

    xiaohongshu: 'xiaohongshu',
    rednote: 'xiaohongshu',
    xhs: 'xiaohongshu',
    xiaohongshuhome: 'xiaohongshuhome',

    bilibili: 'bilibili',
    bili: 'bilibili',

    weibo: 'weibo',
    xinlangweibo: 'weibo',

    x: 'x',

    wechat: 'wechat',
    gzh: 'wechat',
    weixingongzhonghao: 'wechat',
    mp: 'wechat',

    baijiahao: 'baijiahao',
    bjh: 'baijiahao',
    baidu: 'baijiahao',

    toutiaohao: 'toutiaohao',
    toutiao: 'toutiaohao',
    tth: 'toutiaohao',

    zhihu: 'zhihu',
    zh: 'zhihu',

    qiehao: 'qiehao',
    om: 'qiehao',
    tencentom: 'qiehao',

    souhuhao: 'souhuhao',
    sohu: 'souhuhao',
    shh: 'souhuhao',

    wangyihao: 'wangyihao',
    netease: 'wangyihao',
    wyh: 'wangyihao'
  }

  /**
   * 解析标准化平台键
   */
         resolveCanonicalPlatform(platformKey         , platform         )         {
    const raw = (platformKey || platform || '').trim().toLowerCase()
    return PlatformAccountChecker.CANONICAL_MAP[raw] || ''
  }

  /**
   * 构建标准 Cookie 请求头
   */
          buildCookieHeader(cookies                      , domainFilter         )         {
    const list = domainFilter
      ? cookies.filter(item => {
          if (!item.domain) return true
          const domain = item.domain.replace(/^\./, '').toLowerCase()
          return domainFilter.toLowerCase().includes(domain) || domain.includes(domainFilter.toLowerCase())
        })
      : cookies
    return list.map(c => `${c.name}=${c.value}`).join('; ')
  }

  /**
   * 检测平台账号真实登录状态
   * 指标数字：1 为有效，0 为失效，其他数值保留原始细分状态码
   */
         async checkAccountAlive(input                        , readAccountInfo                        )                              {
    const canonical = this.resolveCanonicalPlatform(input.platformKey, input.platform)

    if (!canonical) {
      return {
        code: -2,
        msg: `不支持的平台 [${input.platformKey || input.platform || '未知'}]`,
        data: -2
      }
    }

    let cookieList                       = []
    if (typeof input.cookies === 'string') {
      try {
        const trimmed = input.cookies.trim()
        if (trimmed.startsWith('[')) {
          cookieList = JSON.parse(trimmed)
        } else {
          const parts = trimmed.split(';')
          for (const part of parts) {
            const eqIndex = part.indexOf('=')
            if (eqIndex > 0) {
              cookieList.push({
                name: part.substring(0, eqIndex).trim(),
                value: part.substring(eqIndex + 1).trim()
              })
            }
          }
        }
      } catch {
        return { code: -3, msg: 'Cookie凭据解析失败', data: -3 }
      }
    } else if (Array.isArray(input.cookies)) {
      cookieList = input.cookies.filter(c => c && typeof c.name === 'string' && typeof c.value === 'string')
    }

    if (!cookieList || cookieList.length === 0) {
      return { code: -3, msg: '缺少Cookie凭据', data: -3 }
    }

    // 小红书特殊会话补全：若 Storage 中有 b1 且 Cookie 中缺少，自动合并补入
    if ((canonical === 'xiaohongshu' || canonical === 'xiaohongshuhome') && input.storage) {
      const storageObj = canonical === 'xiaohongshuhome'
        ? input.storage['https://www.xiaohongshu.com'] || input.storage['https://edith.xiaohongshu.com'] || {}
        : input.storage['https://creator.xiaohongshu.com'] || input.storage['https://edith.xiaohongshu.com'] || {}
      const b1 = storageObj.b1
      if (typeof b1 === 'string' && b1) {
        const existing = cookieList.find(c => c.name === 'b1')
        if (existing) {
          existing.value = b1
        } else {
          cookieList.push({ name: 'b1', value: b1, domain: '.xiaohongshu.com', path: '/', secure: true })
        }
      }
    }

    const timeoutMs = typeof input.timeoutMs === 'number' && input.timeoutMs > 0 ? input.timeoutMs : 12000

    if (canonical === 'x' || canonical === 'tiktok') {
      if (!readAccountInfo) return { code: -2, msg: `当前能力包无法核验${canonical === 'x' ? ' X' : ' TikTok'}登录状态`, data: -2 }
      const cookies = cookieList.map(cookie => ({ ...cookie, domain: cookie.domain || (canonical === 'x' ? 'x.com' : 'tiktok.com') }))
      const result = await readAccountInfo({ platformKey: canonical, cookies, signal: AbortSignal.timeout(Math.min(timeoutMs, 15000)) })
      if (result.ok) return { code: 0, msg: '账号授权有效', data: 1 }
      if (result.code === 'AUTH_EXPIRED') return { code: 0, msg: '账号授权已失效', data: 0 }
      return { code: 0, msg: result.error, data: -1 }
    }

    // 允许测试或具备服务模块的环境介入；在桌面客户端 VM 等无该模块的环境下安全降级
    try {
      const serviceModule = typeof this.resolveServiceModule === 'function' ? this.resolveServiceModule() : null
      if (serviceModule?.AccountService) {
        const cookieStr = JSON.stringify(cookieList)
        const accountServiceInstance = new serviceModule.AccountService(cookieStr, canonical)
        const aliveCode = await accountServiceInstance.checkAccountAlive(input.proxy)
        if (aliveCode === 1) {
          return { code: 0, msg: '账号授权有效', data: 1 }
        }
        if (aliveCode === 0) {
          return { code: 0, msg: '账号授权已失效', data: 0 }
        }
        return {
          code: 0,
          msg: aliveCode === -1 ? '无法判断账号登录状态' : `账号检测状态码: ${aliveCode}`,
          data: aliveCode
        }
      }
    } catch {
      // 模块执行失败时继续走下方内置自包含检测
    }

    try {
      let aliveCode = -1
      switch (canonical) {
        case 'shipinhao':
          aliveCode = await this.checkShipinhao(cookieList, timeoutMs)
          break
        case 'douyin':
          aliveCode = await this.checkDouyin(cookieList, timeoutMs)
          break
        case 'kuaishou':
          aliveCode = await this.checkKuaishou(cookieList, timeoutMs)
          break
        case 'xiaohongshu':
          aliveCode = await this.checkXiaohongshu(cookieList, timeoutMs)
          break
        case 'xiaohongshuhome':
          aliveCode = await this.checkXiaohongshuhome(cookieList, timeoutMs)
          break
        case 'bilibili':
          aliveCode = await this.checkBilibili(cookieList, timeoutMs)
          break
        case 'weibo':
          aliveCode = await this.checkWeibo(cookieList, timeoutMs)
          break
        case 'wechat':
          aliveCode = await this.checkWechat(cookieList, timeoutMs)
          break
        case 'baijiahao':
          aliveCode = await this.checkBaijiahao(cookieList, timeoutMs)
          break
        case 'toutiaohao':
          aliveCode = await this.checkToutiaohao(cookieList, timeoutMs)
          break
        case 'zhihu':
          aliveCode = await this.checkZhihu(cookieList, timeoutMs)
          break
        case 'qiehao':
          aliveCode = await this.checkQiehao(cookieList, timeoutMs)
          break
        case 'souhuhao':
          aliveCode = await this.checkSouhuhao(cookieList, timeoutMs)
          break
        case 'wangyihao':
          aliveCode = await this.checkWangyihao(cookieList, timeoutMs)
          break
        default:
          return { code: -2, msg: '不支持的平台', data: -2 }
      }

      if (aliveCode === 1) {
        return { code: 0, msg: '账号授权有效', data: 1 }
      }
      if (aliveCode === 0) {
        return { code: 0, msg: '账号授权已失效', data: 0 }
      }
      return {
        code: 0,
        msg: aliveCode === -1 ? '无法判断账号登录状态' : `账号检测完成 [状态码: ${aliveCode}]`,
        data: aliveCode
      }
    } catch (err     ) {
      const message = err instanceof Error ? err.message : String(err)
      return {
        code: -4,
        msg: `检测账号有效性异常: ${message}`,
        data: -4
      }
    }
  }

  /**
   * 1. 微信视频号检测
   */
          async checkShipinhao(cookies                      , timeoutMs        )                  {
    const cookieHeader = this.buildCookieHeader(cookies)
    const response = await fetch('https://channels.weixin.qq.com/cgi-bin/mmfinderassistant-bin/auth/auth_data', {
      method: 'POST',
      signal: AbortSignal.timeout(timeoutMs),
      headers: {
        'Content-Type': 'application/json',
        Cookie: cookieHeader,
        Referer: 'https://channels.weixin.qq.com'
      },
      body: JSON.stringify({
        timestamp: Date.now(),
        _log_finder_uin: '',
        _log_finder_id: '',
        rawKeyBuff: null,
        pluginSessionId: null,
        scene: 7,
        reqScene: 7
      })
    })

    if (response.status === 401) return 0
    if (!response.ok) return -1

    const json      = await response.json().catch(() => null)
    if (!json) return -1
    const errCode = Number(json?.errCode)
    if ([300330, 300333, 300334, 300342].includes(errCode)) return 0
    const identity = json?.data?.finderUser
    if (errCode === 0 && (identity?.uniqId || identity?.finderUsername)) return 1
    return Number.isFinite(errCode) ? errCode : -1
  }

  /**
   * 2. 抖音检测
   */
          async checkDouyin(cookies                      , timeoutMs        )                  {
    const cookieHeader = this.buildCookieHeader(cookies)
    const response = await fetch('https://creator.douyin.com/web/api/media/user/info', {
      method: 'GET',
      signal: AbortSignal.timeout(timeoutMs),
      headers: {
        Cookie: cookieHeader,
        Referer: 'https://creator.douyin.com/creator-micro/home',
        Origin: 'https://creator.douyin.com'
      }
    })

    if (response.status === 401) return 0
    if (!response.ok) return -1

    const json      = await response.json().catch(() => null)
    if (!json) return -1
    const statusCode = Number(json.status_code)
    if (statusCode === 0) {
      return 1
    }
    const msg = String(json.status_msg || json.status_ms || '')
    if (statusCode === 8 || statusCode === 1000 || msg.includes('未登录')) {
      return 0
    }
    return Number.isFinite(statusCode) ? statusCode : -1
  }

  /**
   * 3. 快手检测
   */
          async checkKuaishou(cookies                      , timeoutMs        )                  {
    const cookieHeader = this.buildCookieHeader(cookies)
    // 与参考 checkKuaiShouLogin / AccountService 一致，按换票响应判断有效性。
    const url = `https://id.kuaishou.com/pass/kuaishou/login/passToken?callback=https%3A%2F%2Fcp.kuaishou.com%2Frest%2Finfra%2Fsts%3FfollowUrl%3Dhttps%253A%252F%252Fpassport.kuaishou.com%252Fpc%252Faccount%252FpassToken%252Fresult%253Fsuccessful%253Dtrue%2526id%253DSSO_1762256569046%2526for%253DpassTokenSuccess%26failUrl%3Dhttps%253A%252F%252Fpassport.kuaishou.com%252Fpc%252Faccount%252FpassToken%252Fresult%253Fsuccessful%253Dfalse%2526id%253DSSO_${Date.now()}%2526for%253DpassTokenSuccess%26setRootDomain%3Dtrue&__loginPage=https%3A%2F%2Fpassport.kuaishou.com%2Fpc%2Faccount%2FpassToken%2Fresult%3Fsuccessful%3Dfalse%26id%3DSSO_${Date.now()}%26for%3DpullTokenFail&sid=kuaishou.web.cp.api`;
    const response = await fetch(url, {
      method: 'GET', redirect: 'manual', signal: AbortSignal.timeout(timeoutMs),
      headers: { Cookie: cookieHeader, Referer: 'https://cp.kuaishou.com/profile', returnSetRootDomainLoginUrl: 'true' }
    })
    const result                                                                           = await response.json().catch(() => null)
    if (!result) return -1
    if (result.result === 100110000 || result.error_msg?.includes('登录')) return 0
    return result.userId ? 1 : -1
  }

  /**
   * 4. 小红书检测
   */
          async checkXiaohongshu(cookies                      , timeoutMs        )                  {
    const cookieHeader = this.buildCookieHeader(cookies)
    const response = await fetch('https://creator.xiaohongshu.com/api/galaxy/user/info', {
      method: 'GET',
      signal: AbortSignal.timeout(timeoutMs),
      headers: {
        Cookie: cookieHeader,
        Referer: 'https://creator.xiaohongshu.com/creator/home',
        Origin: 'https://creator.xiaohongshu.com'
      }
    })

    if (response.status === 401) return 0
    if (!response.ok) return -1

    const json      = await response.json().catch(() => null)
    if (!json) return -1
    const code = Number(json.code)
    const data = json.data
    if ((code === 0 || json.success === true) && (data?.userId || data?.user_id || data?.userName)) {
      return 1
    }
    const msg = String(json.msg || json.message || '')
    if (code === -100 || code === 906 || code === 401 || msg.includes('登录') || msg.includes('未登录')) {
      return 0
    }
    return Number.isFinite(code) ? code : -1
  }

          async checkXiaohongshuhome(cookies                      , timeoutMs        )                  {
    const response = await fetch('https://edith.xiaohongshu.com/api/sns/web/v2/user/me', {
      method: 'GET',
      signal: AbortSignal.timeout(timeoutMs),
      headers: {
        Cookie: this.buildCookieHeader(cookies),
        Referer: 'https://www.xiaohongshu.com/',
        Origin: 'https://www.xiaohongshu.com'
      }
    })
    if (response.status === 401) return 0
    if (!response.ok) return -1
    const json          = await response.json().catch(() => null)
    if (!json || typeof json !== 'object' || Array.isArray(json)) return -1
    const result = json
    const data = result.data && typeof result.data === 'object' && !Array.isArray(result.data)
      ? result.data
      : {}
    if (Number(result.code ?? result.result) === 0 && (data.user_id || data.userId)) return 1
    if (Number(result.code ?? result.result) === -100) return 0
    return -1
  }

  /**
   * 5. 哔哩哔哩检测
   */
          async checkBilibili(cookies                      , timeoutMs        )                  {
    const cookieHeader = this.buildCookieHeader(cookies)
    const response = await fetch('https://api.bilibili.com/x/web-interface/nav', {
      method: 'GET',
      signal: AbortSignal.timeout(timeoutMs),
      headers: {
        Cookie: cookieHeader,
        Referer: 'https://member.bilibili.com/'
      }
    })

    if (response.status === 401) return 0
    if (!response.ok) return -1

    const json      = await response.json().catch(() => null)
    if (!json) return -1
    const code = Number(json.code)
    if (code === 0 && json.data?.isLogin === true && json.data?.mid) {
      return 1
    }
    if (code === -101 || json.data?.isLogin === false) {
      return 0
    }
    return Number.isFinite(code) ? code : -1
  }

  /**
   * 6. 新浪微博检测
   */
          async checkWeibo(cookies                      , timeoutMs        )                  {
    const cookieHeader = this.buildCookieHeader(cookies)
    // 优先调用 profile/info 接口
    try {
      const response = await fetch('https://weibo.com/ajax/profile/info', {
        method: 'GET',
        signal: AbortSignal.timeout(timeoutMs),
        headers: {
          Cookie: cookieHeader,
          Referer: 'https://weibo.com/'
        }
      })
      if (response.status === 401 || response.status === 302) return 0
      if (response.ok) {
        const json      = await response.json().catch(() => null)
        if (json?.ok === 1 && (json?.data?.user?.id || json?.data?.user?.idstr)) {
          return 1
        }
      }
    } catch {}

    // 备用请求首页获取 $CONFIG.islogin 状态
    try {
      const homeRes = await fetch('https://weibo.com/', {
        method: 'GET',
        signal: AbortSignal.timeout(timeoutMs),
        redirect: 'manual',
        headers: {
          Cookie: cookieHeader,
          Referer: 'https://weibo.com/'
        }
      })
      if (homeRes.status >= 300 && homeRes.status < 400) return 0
      const html = await homeRes.text().catch(() => '')
      const match = /(?:window\.)?\$CONFIG\s*=\s*(\{[\s\S]*?\})\s*;/.exec(html)
      if (match) {
        const config = JSON.parse(match[1])
        if (config.islogin === true || config.islogin === 1 || config.islogin === '1') {
          if (config.uid && /^\d+$/.test(String(config.uid))) return 1
        }
        if (config.islogin === false || config.islogin === 0 || config.islogin === '0') {
          return 0
        }
      }
      if (html.includes('login.sina.com.cn') || html.includes('weibo.com/login')) {
        return 0
      }
    } catch {}

    return -1
  }

  /**
   * 7. 微信公众号检测
   */
          async checkWechat(cookies                      , timeoutMs        )                  {
    const cookieHeader = this.buildCookieHeader(cookies)
    const response = await fetch('https://mp.weixin.qq.com/cgi-bin/loginpage?url=%2Fcgi-bin%2Fhome', {
      method: 'GET',
      signal: AbortSignal.timeout(timeoutMs),
      redirect: 'follow',
      headers: {
        Cookie: cookieHeader,
        Referer: 'https://mp.weixin.qq.com/'
      }
    })

    if (response.status === 401) return 0
    const html = await response.text().catch(() => '')
    const currentUrl = response.url || ''
    const uinMatch = /uin:\s*["']?(\d+)["']?/.exec(html) || /(?:^|;|\s)uin\s*=\s*["']?(\d+)["']?/.exec(html)
    const tokenMatch = /(?:[?&]|&amp;)token=([0-9a-zA-Z]{3,})/.exec(html) ||
      /token:\s*["']?([0-9a-zA-Z]{3,})["']?/.exec(html) ||
      /[?&]token=([0-9a-zA-Z]{3,})/.exec(currentUrl)
    const uin = uinMatch?.[1] || ''
    const token = tokenMatch?.[1] || ''
    if (/^\d{3,}$/.test(uin) && !/^0+$/.test(uin) && /^[0-9a-zA-Z]{3,}$/.test(token)) {
      return 1
    }
    if (html.includes('scan_login') || html.includes('loginpage') || html.includes('二维码登录')) {
      return 0
    }
    return -1
  }

  /**
   * 8. 百家号检测
   */
          async checkBaijiahao(cookies                      , timeoutMs        )                  {
    const cookieHeader = this.buildCookieHeader(cookies)
    const response = await fetch('https://baijiahao.baidu.com/builder/app/appinfo', {
      method: 'GET',
      signal: AbortSignal.timeout(timeoutMs),
      headers: {
        Cookie: cookieHeader,
        Referer: 'https://baijiahao.baidu.com/'
      }
    })

    if (response.status === 401) return 0
    if (!response.ok) return -1

    const json      = await response.json().catch(() => null)
    if (!json) return -1
    const errno = Number(json.errno ?? json.code ?? -1)
    const data = json.data
    const user = data?.user || data
    if (errno === 0 && (user?.app_id || user?.id || data?.app_id || user?.name || user?.userName)) {
      return 1
    }
    const msg = String(json.errmsg || json.msg || '')
    if (errno === 10001401 || (msg.includes('登录') && !msg.includes('创作者'))) {
      return 0
    }
    return errno !== 0 && Number.isFinite(errno) ? errno : -1
  }

  /**
   * 9. 头条号检测
   */
          async checkToutiaohao(cookies                      , timeoutMs        )                  {
    const cookieHeader = this.buildCookieHeader(cookies)
    const response = await fetch('https://mp.toutiao.com/mp/agw/media/get_media_info', {
      method: 'GET',
      signal: AbortSignal.timeout(timeoutMs),
      headers: {
        Cookie: cookieHeader,
        Referer: 'https://mp.toutiao.com/'
      }
    })

    if (response.status === 401) return 0
    if (!response.ok) return -1

    const json      = await response.json().catch(() => null)
    if (!json) return -1
    const code = Number(json.code)
    const user = json.data?.user || json.data
    if (code === 0 && (user?.id || user?.user_id || user?.screen_name || user?.name)) {
      return 1
    }
    const msg = String(json.message || json.msg || '')
    if (code === 100004 || msg.includes('login') || msg.includes('未登录')) {
      return 0
    }
    return code !== 0 && Number.isFinite(code) ? code : -1
  }

  /**
   * 10. 知乎检测
   */
          async checkZhihu(cookies                      , timeoutMs        )                  {
    const cookieHeader = this.buildCookieHeader(cookies)
    const response = await fetch('https://www.zhihu.com/api/v4/me?include=is_realname,name', {
      method: 'GET',
      signal: AbortSignal.timeout(timeoutMs),
      headers: {
        Cookie: cookieHeader,
        Referer: 'https://www.zhihu.com/'
      }
    })

    if (response.status === 401) return 0
    if (!response.ok) return -1

    const json      = await response.json().catch(() => null)
    if (!json) return -1
    if ((json.id || json.url_token) && json.name && !json.error) {
      return 1
    }
    const errCode = Number(json.error?.code ?? json.code ?? 0)
    const msg = String(json.error?.message || json.msg || '')
    if (errCode === 100 || errCode === 102 || msg.includes('TICKET_NOT_EXIST') || msg.includes('未登录')) {
      return 0
    }
    return errCode !== 0 ? errCode : -1
  }

  /**
   * 11. 企鹅号检测
   */
          async checkQiehao(cookies                      , timeoutMs        )                  {
    const cookieHeader = this.buildCookieHeader(cookies)
    const response = await fetch('https://om.qq.com/mindex/homeInfo?app=all&relogin=1', {
      method: 'GET',
      signal: AbortSignal.timeout(timeoutMs),
      headers: {
        Cookie: cookieHeader,
        Referer: 'https://om.qq.com/'
      }
    })

    if (response.status === 401 || response.status === 403) return 0
    if (!response.ok) return -1

    const json      = await response.json().catch(() => null)
    if (!json) return -1
    const code = Number(json.code ?? json.response?.code ?? -1)
    const data = json.data || json.response?.data
    const cpInfo = data?.cpInfo || data
    const msg = String(json.msg || json.response?.msg || '')
    if (code === 1001 || code === 1002 || code === -10403 || msg.toLowerCase().includes('login') || msg.includes('未登录')) {
      return 0
    }
    if (code === 0 && (cpInfo?.medianame || cpInfo?.media_name || cpInfo?.name || cpInfo?.mediaid || cpInfo?.media_id || cpInfo?.uin)) {
      return 1
    }
    return code !== 0 && Number.isFinite(code) ? code : -1
  }

  /**
   * 12. 搜狐号检测
   */
          async checkSouhuhao(cookies                      , timeoutMs        )                  {
    const cookieHeader = this.buildCookieHeader(cookies)
    const mpCvCookie = cookies.find(item => item.name === 'mp-cv')?.value || ''
    const extraHeaders                         = mpCvCookie ? { 'sp-cm': mpCvCookie, 'mp-cv': mpCvCookie } : {}
    const response = await fetch('https://mp.sohu.com/mpbp/bp/account/listV2', {
      method: 'GET',
      signal: AbortSignal.timeout(timeoutMs),
      headers: {
        Cookie: cookieHeader,
        Referer: 'https://mp.sohu.com/',
        ...extraHeaders
      }
    })

    if (response.status === 401) return 0
    if (!response.ok) return -1

    const json      = await response.json().catch(() => null)
    if (!json) return -1
    const code = Number(json.code ?? -1)
    if ((code === 2000000 || code === 0) && json.data) {
      return 1
    }
    const msg = String(json.msg || json.message || '')
    if (code === 1211 || (msg.includes('登录') && !msg.includes('创作者'))) {
      return 0
    }
    return code !== 0 && Number.isFinite(code) ? code : -1
  }

  /**
   * 13. 网易号检测
   */
          async checkWangyihao(cookies                      , timeoutMs        )                  {
    const cookieHeader = this.buildCookieHeader(cookies)
    const response = await fetch('https://mp.163.com/wemedia/navinfo.do', {
      method: 'GET',
      signal: AbortSignal.timeout(timeoutMs),
      headers: {
        Cookie: cookieHeader,
        Referer: 'https://mp.163.com/'
      }
    })

    if (response.status === 401) return 0
    if (!response.ok) return -1

    const json      = await response.json().catch(() => null)
    if (!json) return -1
    const code = Number(json.code ?? -1)
    const data = json.data
    if ((code === 1 || code === 0) && (data?.wemediaId || data?.userId || data?.tname || data?.name)) {
      return 1
    }
    const msg = String(json.msg || json.message || '')
    if (code === 100021 || msg.includes('未登录')) {
      return 0
    }
    return code !== 0 && Number.isFinite(code) ? code : -1
  }

  /**
   * 解析外部平台服务模块（支持外部扩展与测试注入）
   */
         resolveServiceModule()      {
    try {
      // @ts-ignore
      return typeof require === 'function' ? require('../reference/account-facade.ts') : null
    } catch {
      return null
    }
  }
}

const platformAccountChecker = new PlatformAccountChecker()

async function checkAccountAlive(input                        , readAccountInfo                        )                              {
  return platformAccountChecker.checkAccountAlive(input, readAccountInfo)
}

if (typeof module === 'object' && module.exports) {
  module.exports = {
    PlatformAccountChecker,
    platformAccountChecker,
    checkAccountAlive
  }
}
; return input => checkAccountAlive(input, getAccountInfo) })()
  function loggedIn(platform, response) {
    return Boolean(accountAdapters[platform]?.identity(response) || detectors[platform]?.(response?.data || response))
  }
  function hasPublishCredentials(platform, storage) {
    return accountAdapters[platform]?.hasPublishCredentials?.(storage) === true
  }
  async function run({ desktop, task, tabId, signal, rpa, onProgress = () => {} }) {
    if (
      task.mode !== 'check' &&
      task.platform.publishCredentialsTimeoutMs &&
      !desktop.capabilities?.includes('session-publish-credentials-v1')
    )
      throw new Error('请更新客户端后使用抖音授权，当前客户端无法等待发布凭据。')
    if (task.platform.accountInfo && !desktop.getAccountInfo) throw new Error('请升级客户端后使用账号信息核验授权。')
    if (task.platform.documentPaths?.length && !desktop.capabilities?.includes('session-document-v1'))
      throw new Error('请升级客户端后使用此平台授权。')
    if (!desktop.observeSession) throw new Error('客户端版本过低，请更新客户端以使用账号授权。')
    if (signal?.aborted) throw new Error('已取消授权。')
    const checked = (result) => {
      if (!result?.ok) throw new Error(result?.error || '客户端操作未完成。')
      return result
    }
    onProgress('正在准备平台登录状态观察…')
    const useObservedIdentity = task.platform.useObservedIdentity === true
    const observer = checked(
      await desktop.observeSession({
        tabId,
        origins: task.platform.origins,
        paths: task.platform.responsePaths || [task.platform.responsePath],
        documentPaths: task.platform.documentPaths || [],
        metadataOnly: Boolean(task.platform.accountInfo && task.platform.key !== 'wechat' && !useObservedIdentity),
        storageKeys: task.platform.storageKeys,
        publicKey: task.publicKey,
        operationId: task.id
      })
    )
    let transition = task.platform.authorizationTransition
    let cursor = 0
    let identity = null
    let detected = false
    let detectedAt = 0
    let accountInfoTriggered =
      Boolean(transition) || useObservedIdentity ||
      [
        'xiaohongshuhome',
        'x',
        'bilibili',
        'baijiahao',
        'toutiaohao',
        'zhihu',
        'qiehao',
        'souhuhao',
        'wangyihao'
      ].includes(task.platform.key)
    let lastAccountInfoAt = 0
    let accountMessage = ''
    let identityFromWechatDocument = false
    let identityRefreshTriggered = false
    let nextWechatIdentityRefreshAt = Date.now() + 12000
    try {
      if (signal?.aborted) throw new Error('已取消授权。')
      onProgress('正在打开平台登录页…')
      checked(await desktop.navigate({ id: tabId, url: task.platform.url }))
      while (Date.now() < task.expiresAt) {
        if (!task.platform.accountInfo && desktop.refreshIdentity && task.platform.identityRequest)
          await desktop.refreshIdentity()
        if (signal?.aborted) throw new Error('已取消授权。')
        const state = checked(await desktop.readSession({ id: observer.id, cursor }))
        cursor = state.cursor
        for (const response of state.responses) {
          if (transition) continue
          if (
            task.mode === 'check' &&
            !useObservedIdentity &&
            rpa?.expired(task.platform.key, response.body, response.status)
          ) {
            const { ok, ...envelope } = checked(await desktop.captureSession({ id: observer.id, outcome: 'invalid' }))
            return envelope
          }
          const responsePath = new URL(response.url).pathname
          const matched =
            task.platform.origins.includes(new URL(response.url).origin) &&
            ((task.platform.responsePaths || [task.platform.responsePath]).some((part) =>
              task.platform.key === 'bilibili' ? responsePath === part : responsePath.includes(part)
            ) ||
              task.platform.documentPaths?.includes(responsePath))
          if (matched && response.status >= 200 && response.status < 300) {
            if (task.platform.key === 'wechat') {
              if (task.platform.documentPaths?.includes(responsePath)) {
                const pageIdentity = rpa?.identity(task.platform.key, response.body)
                if (pageIdentity?.platformUserId) {
                  identity = pageIdentity
                  detected = true
                  detectedAt = Date.now()
                  identityFromWechatDocument = true
                }
              }
              if (rpa?.authorizationSignal?.(task.platform.key, response.body, response.url)) {
                accountInfoTriggered = true
                if (!identityRefreshTriggered && desktop.refreshIdentity && task.platform.identityRequest) {
                  identityRefreshTriggered = true
                  onProgress('公众号登录成功，正在读取官方账号信息…')
                  await desktop.refreshIdentity()
                }
              }
            } else if (useObservedIdentity) {
              const observed = rpa?.identity(task.platform.key, response.body, response.url)
              if (observed?.platformUserId) {
                identity = observed
                detected = true
                detectedAt = Date.now()
              } else if (rpa?.expired(task.platform.key, response.body, response.status)) {
                identity = null
                detected = false
              }
            } else if (task.platform.accountInfo) accountInfoTriggered = true
            else if (!detected) {
              identity = rpa?.identity(task.platform.key, response.body, response.url)
              detected = Boolean(identity)
              detectedAt = Date.now()
            }
          }
        }
        if (task.platform.accountInfo && accountInfoTriggered && !detected && Date.now() - lastAccountInfoAt >= 3000) {
          lastAccountInfoAt = Date.now()
          if (useObservedIdentity && task.platform.identityRequest) {
            try {
              await desktop.refreshIdentity?.()
            } catch {
              /* 页面跳转期间继续由当前会话核验。 */
            }
          }
          if (signal?.aborted) throw new Error('已取消授权。')
          const account = await desktop.getAccountInfo({ id: observer.id, ...(transition ? { platformKey: transition.platformKey } : {}) })
          if (signal?.aborted) throw new Error('已取消授权。')
          accountMessage = account.error || ''
          if (task.mode === 'check' && account.code === 'AUTH_EXPIRED') {
            const { ok, ...envelope } = checked(await desktop.captureSession({ id: observer.id, outcome: 'invalid' }))
            return envelope
          }
          if (account.ok && account.identity?.platformUserId) {
            if (transition) {
              const nextUrl = transition.nextUrl
              transition = null
              task.platform.url = nextUrl
              accountInfoTriggered = true
              lastAccountInfoAt = 0
              checked(await desktop.navigate({ id: tabId, url: nextUrl }))
              continue
            }
            identity = account.identity
            detected = true
            detectedAt = Date.now()
          }
        }
        if (
          task.platform.key === 'wechat' &&
          desktop.refreshIdentity &&
          task.platform.identityRequest &&
          !detected &&
          Date.now() >= nextWechatIdentityRefreshAt
        ) {
          nextWechatIdentityRefreshAt = Date.now() + 30000
          onProgress('正在通过公众号当前会话确认登录状态…')
          await desktop.refreshIdentity()
        }
        const keys = Object.values(state.storageKeys).flat()
        const ready =
          task.platform.key === 'xiaohongshu'
            ? Boolean(state.storageKeys['https://creator.xiaohongshu.com']?.includes('b1'))
            : task.platform.key === 'xiaohongshuhome' ? keys.includes('b1')
            : (task.platform.requiredStorageKeys || []).every((key) =>
                state.storageKeys[new URL(task.platform.url).origin]?.includes(key)
              )
        // 视频号参考流程需要等待登录后的 Cookie 落盘，等待结束仍须服务端核验身份。
        if (detected && ready && Date.now() - detectedAt >= (task.platform.settleMs || 0)) {
          if (signal?.aborted) throw new Error('已取消授权。')
          onProgress('正在核验账号身份…')
          if (task.platform.accountInfo && !useObservedIdentity) {
            const account = await desktop.getAccountInfo({ id: observer.id, ...(transition ? { platformKey: transition.platformKey } : {}) })
            if (signal?.aborted) throw new Error('已取消授权。')
            if (task.mode === 'check' && account.code === 'AUTH_EXPIRED') {
              const { ok, ...envelope } = checked(await desktop.captureSession({ id: observer.id, outcome: 'invalid' }))
              return envelope
            }
            if (account.ok && account.identity?.platformUserId) {
              if (
                identityFromWechatDocument &&
                task.platform.key === 'wechat' &&
                account.identity.platformUserId !== identity.platformUserId
              )
                throw new Error('公众号官方登录页与会话核验身份不一致，已停止授权。')
              identity = account.identity
            } else if (task.platform.key === 'wechat' && identityFromWechatDocument)
              accountMessage = account.error || ''
            else {
              detected = false
              accountMessage = account.error || ''
              continue
            }
          }
          if (task.mode !== 'check' && task.platform.publishCredentialsTimeoutMs)
            onProgress('已核验抖音账号，正在等待发布凭据…')
          const result = checked(await desktop.captureSession({ id: observer.id, identity }))
          const { ok, ...envelope } = result
          return envelope
        }
        const unreadable = !detected && state.diagnostics?.failedResponses > 0 && !state.diagnostics?.parsedResponses
        onProgress(
          accountMessage ||
            (unreadable
              ? '已发现平台登录接口，但响应读取未完成。可返回授权页点击“重试保存”，保留当前登录状态重新采集。'
              : detected
                ? '已登录，正在等待平台会话数据完整…'
                : '请在平台窗口中扫码或登录…')
        )
        await new Promise((resolve) => setTimeout(resolve, 1500))
      }
      throw new Error('授权已超时，请重新开始。')
    } finally {
      try {
        await desktop.closeSession({ id: observer.id })
      } catch {
        /* 页面销毁时关闭桥接可能已不可用，保留原始任务结果。 */
      }
    }
  }
  const api = Object.freeze({
    version,
    run,
    loggedIn,
    catalog,
    getAccountInfo,
    resolveAuthorizationPlatform,
    checkAccountAlive,
    hasPublishCredentials
  })
  if (typeof module === 'object' && module.exports) module.exports = api
  if (typeof window === 'object') window.MediaPlatform = api
})()
