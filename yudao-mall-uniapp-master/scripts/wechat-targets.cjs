const { createInterface } = require('node:readline/promises');
const aliases = require('./wechat-apps.json');

const isAppId = value => typeof value === 'string' && /^wx[0-9a-f]{16}$/.test(value);
function expectedId(target) {
  const id = Object.hasOwn(aliases, target) ? aliases[target].appid : target;
  if (!isAppId(id)) throw new Error('无效的小程序目标');
  return id;
}

// Only these public fields may reach the release record. Never use a server name as a file path.
function publicTarget(row) {
  const name = typeof row?.name === 'string' ? row.name.trim() : '';
  if (!isAppId(row?.appid) || !name || /[\p{Cc}\p{Cf}]/u.test(name)) {
    throw new Error('后台小程序信息异常，请核对名称和 AppID');
  }
  const target = Object.keys(aliases).find(key => aliases[key].appid === row.appid) || row.appid;
  return {target, appid:row.appid, name};
}

async function request(url, token, get) {
  const headers = {'tenant-id':'1', Accept:'application/json'};
  if (token) headers.Authorization = 'Bearer ' + token;
  let response, result;
  try {
    response = await get(url, {headers, redirect:'error', signal:AbortSignal.timeout(15000)});
    if (response.ok) result = await response.json();
  } catch {
    throw new Error('无法读取票务后台，请检查网络或接口状态');
  }
  if ([401,403].includes(response.status) || [401,403].includes(result?.code)) {
    throw new Error('请检查后台登录有效期和小程序查询权限');
  }
  if (!response.ok || result?.code !== 0) {
    throw new Error(token ? '后台小程序列表读取失败' : '无法核对小程序，请检查 AppID 和后台启用状态');
  }
  return result.data;
}

async function discover(api, {selector, token, allEnabled=false, list=false}, get=fetch) {
  if (typeof selector === 'string') selector = selector.trim();
  if (selector === '' || (selector && allEnabled)) throw new Error('请指定单个小程序，或单独使用 --all-enabled');
  if (isAppId(selector)) {
    const data = await request(api + '/ticket/catalog?appid=' + selector, null, get);
    if (data?.channel?.appid !== selector) throw new Error('后台返回的 AppID 与指定目标不一致');
    return [publicTarget(data.channel)];
  }
  if (selector && /^wx/i.test(selector)) throw new Error('请核对 AppID 格式');
  if (!token) throw new Error('读取列表需要 TICKET_ADMIN_TOKEN。也可用 npm run build:app -- 后台已启用的AppID 单独打包');
  const url = new URL('/admin-api/ticket/channel/list',api);
  const data = await request(url.href, token, get);
  if (!Array.isArray(data)) throw new Error('后台小程序列表格式异常');
  const rows = data.filter(item => item?.enabled === true || item?.enabled === 1).map(publicTarget);
  if (new Set(rows.map(row => row.appid)).size !== rows.length) throw new Error('后台 AppID 重复');
  if (!rows.length) throw new Error('当前没有已启用的小程序');
  if (allEnabled || list) return rows;
  if (selector) {
    const matches = rows.filter(row => row.name === selector);
    if (matches.length !== 1) throw new Error('名称不存在或重名，请改用完整 AppID');
    return matches;
  }
  if (!process.stdin.isTTY) throw new Error('请明确指定名称或 AppID');
  printApps(rows);
  const rl = createInterface({input:process.stdin,output:process.stdout});
  try {
    const choice = (await rl.question('输入一个小程序序号，回车取消 > ')).trim();
    if (!/^[1-9]\d*$/.test(choice) || !rows[Number(choice)-1]) throw new Error('未选择有效小程序，操作已取消');
    return [rows[Number(choice)-1]];
  } finally {
    rl.close();
  }
}
function printApps(rows) {
  rows.forEach(({appid,name},i) => console.log(i+1, name, appid));
}
module.exports = {expectedId, discover, printApps};
