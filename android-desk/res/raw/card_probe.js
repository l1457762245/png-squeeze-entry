// The caller supplies the platform index. Only the foreground, top-level first-party page is eligible.
(function (site) {
  'use strict';
  const origins = [
    ['https://muse.ai','https://www.muse.ai'],
    ['https://chatgpt.com','https://www.chatgpt.com'],
    ['https://www.doubao.com','https://doubao.com'],
    ['https://chat.deepseek.com'],
    ['https://claude.ai']
  ];
  if (self !== top || !origins[site] || !origins[site].includes(location.origin) ||
      document.visibilityState !== 'visible' || document.readyState === 'loading') return null;
  const out = {};
  const excluded = 'article,[role=log],[role=feed],pre,code,blockquote,[contenteditable]:not([contenteditable=false]),input,textarea,select,script,style,iframe,[inert],[hidden],[aria-hidden=true],[data-message-id],[data-message-author-role],[data-testid*="message" i],[class*="chat-message" i],[class*="conversation-turn" i]';
  const clean = str => (str || '').replace(/[\u200b-\u200f\u202a-\u202e\u2066-\u2069]/g,'').replace(/\s+/g,' ').trim();
  function shown(el) {
    if (!el || el.closest(excluded)) return false;
    const r = el.getBoundingClientRect();
    if (r.width <= 0 || r.height <= 0 || r.bottom <= 0 || r.right <= 0 || r.top >= innerHeight || r.left >= innerWidth) return false;
    for (let t = el; t && t !== document.documentElement; t = t.parentElement) {
      const s = getComputedStyle(t);
      if (s.display === 'none' || s.visibility !== 'visible' || +s.opacity === 0) return false;
    }
    return true;
  }
  const visible = (selector, max=32, root=document) => Array.from(root.querySelectorAll(selector)).slice(0,max).filter(shown);
  function caption(el) {
    return clean(el.getAttribute('aria-label') || el.getAttribute('alt') || el.getAttribute('title') || '');
  }
  // No document-wide text access. Skip form values, chat containers, invisible children and oversized panels.
  function words(el, limit) {
    if (!shown(el)) return '';
    const nodes = document.createTreeWalker(el, NodeFilter.SHOW_TEXT);
    let pieces = [], n, len = 0, count = 0;
    while ((n=nodes.nextNode())) {
      if (++count > 100) return '';
      const p = n.parentElement;
      if (!shown(p)) continue;
      const s = clean(n.nodeValue);
      if (!s) continue;
      if ((len+=s.length) > limit) return '';
      pieces.push(s);
    }
    return clean(pieces.join(' '));
  }
  const controls = visible('header button,nav button,aside button,[role=menuitem],button[aria-label],a[aria-label],button[data-testid],[role=button][aria-label],a[href*="login"],a[href*="sign-in"],form button,main button,body > button',90);
  let account = false, signin = false, avatar = null;
  for (const el of controls) {
    const tag = el.getAttribute('data-testid') || '';
    const labels = [caption(el),words(el,54)];
    if (/^(?:accounts-profile-button|profile-menu-button|account-menu-button|user-menu-button|user-profile-button)$/i.test(tag) ||
        labels.some(x=>/^(?:log ?out|sign ?out|my account|(?:open |your |my )?(?:user|account|profile) menu|manage (?:my |your )?account|个人资料菜单|个人账户菜单|个人账号菜单|帐户菜单|账户菜单|账号菜单|打开个人资料菜单|打开用户菜单|退出登[录入]|登出|管理我的账号|我的账户|我的账号)$/i.test(x))) {
      account = true;
      const img = el.querySelector('img');
      if (shown(img)) avatar=img;
    }
    if (labels.some(x=>/^(?:log ?in|sign ?in|log in to (?:muse|chatgpt|claude|deepseek)|sign in to continue|登录|登入|重新登录|立即登录|登录或注册|登录\s*\/\s*注册|注册或登录)$/i.test(x))) signin=true;
  }
  if (navigator.onLine === false) return {state:'error'};
  if (signin) return {state: account ? 'unknown' : 'out'};
  if (site!==0) return {state:account?'in':'unknown'};
  // Only the signed-in identity in a dedicated profile field. Mask locally before crossing the boundary.
  const identities=visible('[data-testid="account-email"],[data-testid="user-email"],[data-testid="profile-email"],[aria-label="Account email" i],[aria-label="账号邮箱"],[aria-label="账户邮箱"],[data-testid="account-menu"],[data-testid="profile-menu"],[role="menu"][aria-label="Account menu" i]',6);
  const shortIds=new Set();
  for (const el of identities) {
    const text=words(el,200);
    const mail=text.match(/(?:^|\s)([a-z0-9._+\-]{1,64})@([a-z0-9.-]{1,64}\.[a-z]{2,15})(?=$|\s)/ig)||[];
    for(const item of mail){
      const [part,domain]=item.trim().toLowerCase().split('@');
      const lead=part.slice(0,part.length>6?3:1),tail=part.length>3?part.slice(-2):'';
      shortIds.add(lead+'***'+tail+'@'+domain);
    }
  }
  if(shortIds.size===1){out.hint=Array.from(shortIds)[0];account=true;}
  if(shortIds.size>1)return {state:'unknown'};
  // Muse usage is independent of video generation counts.
  const panels = new Set(visible('[data-testid*="usage" i],[data-testid*="quota" i],[data-testid*="limit" i],[data-testid*="balance" i],[aria-label*="usage" i],[aria-label*="quota" i],[aria-label*="用量"],[aria-label*="额度"],[role="status"],[role="alert"],[role=progressbar],progress,[role=dialog],[role=menu],dialog',28));
  const headers = visible('h1,h2,h3,h4,[role=heading],legend',30);
  for(const e of headers) {
    if(/^(?:my usage|usage(?: limits?| information)?|weekly (?:limit|usage)|additional tokens|video (?:usage|generations?|limits?)|用量|使用情况|本周用量|每周用量|剩余额度|视频生成额度|视频生成次数|额外词元|额外用量)$/i.test(words(e,40))){
      const area = e.closest('section,fieldset,[role=region]') || e.parentElement;
      if (area && !/^(?:BODY|MAIN|HTML)$/.test(area.tagName)) panels.add(area);
    }
  }
  const candidates = {};
  function record(k,v) {
    if (candidates[k]===undefined) candidates[k]=v;
    else if (candidates[k]!==v) candidates[k]=null;
  }
  const normNum = a=>Number(a.replace(/[,， ]/g,''));
  function parse(s) {
    if (!s || s.length>800) return;
    // Percentages require explicit weekly/usage wording. A remaining percentage has opposite polarity.
    const re=/(?:每周|本周|每星期)(?:使用量|用量|额度|限额|使用情况)?\s*(?:已使用|已用|消耗|使用了|已消耗|剩余|还剩)?\s*[:：]?\s*(\d{1,3}(?:\.\d+)?)\s*%|(?:weekly (?:token )?(?:usage|limit|allowance|quota)|usage this week)\s*(?:used|remaining|left)?\s*[:：]?\s*(\d{1,3}(?:\.\d+)?)\s*%(?:\s*(?:used|left|remaining))?|(\d{1,3}(?:\.\d+)?)\s*%\s*(?:of (?:your |the )?weekly (?:usage|limit|allowance|quota)(?: used)?|(?:used|left|remaining) this week|本周(?:已用|剩余))/ig;
    let m;
    while((m=re.exec(s))){
      const n=+(m[1]||m[2]||m[3]);
      if(n<=100)record('used',Math.round((/left|remaining|剩余|还剩/i.test(m[0])?100-n:n)*100)/100);
    }
    const usageLine=s.match(/(?:^|[\s·|])(?:usage|用量|使用情况)\s*[:：]?\s*(\d{1,3}(?:\.\d+)?)\s*%\s*(used|left|remaining|已用|剩余)/i);
    if(usageLine&&!/(?:额外|extra|additional|video|storage|视频|存储)\s*$/i.test(s.slice(0,usageLine.index))&&+usageLine[1]<=100){
      record('used',Math.round((/left|remaining|剩余/i.test(usageLine[2])?100-Number(usageLine[1]):Number(usageLine[1]))*100)/100);
    }
    if(!/extra|additional|额外|视频|video|storage|存储/i.test(s) && /用量|使用情况|限额|usage|weekly limit/i.test(s) && (s.match(/%/g)||[]).length===1) {
      m=s.match(/(?:已用|已使用|已消耗|used|剩余|remaining)\s*[:：]?\s*(\d{1,3}(?:\.\d+)?)\s*%|(\d{1,3}(?:\.\d+)?)\s*%\s*(?:used|remaining|left)/i);
      if(m && +(m[1]||m[2])<=100)record('used',Math.round((/remaining|left|剩余/i.test(m[0])?100-+(m[1]||m[2]):+(m[1]||m[2]))*100)/100);
    }
    const video=/(?:视频(?:生成)?(?:次数|数量|额度)?\s*[:：]?\s*(?:还?剩(?:余|下)?|余|可用|可生成|还可生成)(?:次数|额度)?\s*[:：]?\s*(\d{1,6})\s*(?:次|条|个|段)?|(?:剩余|还剩|还可生成|可生成)\s*[:：]?\s*(\d{1,6})\s*(?:次|个|条|段)?\s*(?:生成)?视频|(?:video (?:generations?|credits?)|videos?)\s*(?:remaining|left|available)\s*[:：]?\s*(\d{1,6})|(\d{1,6})\s*(?:videos?|video generations?|video credits?)\s*(?:remaining|left|available)|(?:video generations?|videos?)\s*[:：]?\s*(\d{1,6})\s*(?:remaining|left))(?!(?:\d|[.,，]\d|\s*[%/％]))/ig;
    while((m=video.exec(s)))if(!/credits?/i.test(m[0])&&!/[\d.,，]/.test(s[m.index-1]||''))record('video',+(m[1]||m[2]||m[3]||m[4]||m[5]));
    const extra=/(?:额外(?:的)?(?:词元|代币|令牌|tokens?)\s*(?:余额|还剩|剩余|可用)?|(?:additional|extra)(?: muse)? tokens?(?: balance| left| remaining)?)\s*[:：]?\s*(\d[\d,，]*(?:\.\d+)?)\s*(亿|万|[kmb])?(?![\d.,，]|\s*[%％])|(\d[\d,，]*(?:\.\d+)?)\s*(亿|万|[kmb])?\s*(?:个)?\s*(?:额外(?:的)?(?:词元|代币|令牌)|(?:additional|extra)(?: muse)? tokens?)(?: remaining| left)?/ig;
    while((m=extra.exec(s))){
      if(/(?:buy|purchase|购买|已用|used|消耗|已使用|use|spent)\s*[:：]?\s*$/i.test(s.slice(Math.max(0,m.index-16),m.index)) || /^(?:\s*(?:used|spent|已用|已消耗))/i.test(s.slice(extra.lastIndex)))continue;
      let n=normNum(m[1]||m[3]);
      if(Number.isFinite(n)&&n<=1e14)record('extra',String(n)+(m[2]||m[4]||'').toUpperCase());
    }
    if (/额外|额外用量/.test(s) && (m=s.match(/(?:还?剩(?:余|下)?|余)\s*(\d+(?:\.\d+)?)\s*(亿|万)?\s*个?词元/)))record('extra',String(+m[1])+(m[2]||''));
    const reset=/(?:将于|重置(?:日期|时间)?(?:为|于)?\s*[:：]?\s*)?((?:\d{4}年)?\d{1,2}月\s*\d{1,2}日(?:\s*\d\d?:\d\d)?)\s*(?:后|将)?重置|重置(?:日期|时间)?(?:为|于)?\s*[:：]?\s*((?:\d{4}年)?\d{1,2}月\s*\d{1,2}日(?:\s*\d\d?:\d\d)?)|resets?(?: on| at)?\s*[:：]?\s*((?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\.? \d{1,2}(?:, \d{4})?|\d{4}-\d\d?-\d\d?)/ig;
    while((m=reset.exec(s)))record('reset',clean(m[1]||m[2]||m[3]));
  }
  for(const el of panels){
    if(!shown(el))continue;
    const tag=el.getAttribute('data-testid')||'';
    const text=clean(caption(el)+' '+words(el,760));
    if(/(?:payment|checkout|purchase|支付|结账|购买确认)/i.test(text) || el.querySelector('input[type=password]'))continue;
    if(/(?:usage|quota|balance|limits?|weekly|videos?|tokens? |用量|使用情况|生成次数|视频|额度|额外词元|限额)/i.test(text+' '+tag)){
      parse(text);
      if (/^(?:weekly-usage|weekly-usage-progress|weekly-usage-bar)$/.test(tag) && !/remaining|剩余|left/i.test(text)) {
        const v=el.getAttribute('aria-valuenow'), max=el.getAttribute('aria-valuemax');
        if (v!=null && /^\d{1,3}(\.\d+)?$/.test(v) && +v<=100 && max==='100')record('used',+v);
      }
    }
  }
  for (const key of ['used','extra','video','reset']) if (candidates[key]!=null) out[key]=candidates[key];
  // Quota copy from a marketing or help page does not identify a signed-in user.
  const personal=visible('[data-testid="account-usage"],[data-testid="usage-settings"],[data-testid="weekly-usage"],[aria-label="Your usage" i],[aria-label="我的用量"]',4);
  if (personal.length && (out.used!=null || out.extra!=null || out.video!=null)) account=true;
  if (!account) return {state:'unknown'};
  out.state='in';
  const explicit=visible('[data-testid="assistant-display-name"],[data-testid="muse-display-name"],[data-testid="ai-name"],[data-testid="muse-name"],[data-testid="assistant-name"],[data-testid="persona-name"],[aria-label="Muse name"],[aria-label="AI 名字"],[aria-label="Muse 名称"]',4);
  if(explicit.length===1) {
    const name=words(explicit[0],32);
    if (name && !/[@:\/\\=\r\n]|[0-9]{5}/.test(name)) out.name=name;
  }
  if(!out.name){
    const names=new Set();
    for(const el of visible('header [aria-label],nav [aria-label],header h1,[role="banner"] [aria-label],img[alt]',30)){
      const match=caption(el).match(/^(?:Muse name|AI name|Assistant name|AI 名称|AI 名字|助手名|Muse 名称)\s*[:：]\s*([^@:/\\]{1,32})$/i);
      if (match&&!/[0-9]{5}/.test(match[1]))names.add(clean(match[1]));
    }
    if(names.size===1)out.name=Array.from(names)[0];
  }
  const portraits=visible('img[data-testid="muse-avatar"],[data-testid="assistant-avatar"] img,img[data-testid="assistant-avatar"],[data-testid="muse-avatar"] img,img[alt="Muse avatar" i],img[alt="AI 头像"],img[alt="Muse 头像"]',4);
  if(portraits.length===1)avatar=portraits[0];
  if (!avatar) avatar=visible('img[data-testid="profile-avatar"],img[alt="Profile picture" i],img[alt="Your profile picture" i],img[alt="个人头像"]',3)[0];
  if (shown(avatar) && avatar.complete && avatar.naturalWidth && avatar.naturalHeight) {
    try {
      const c=document.createElement('canvas');c.width=c.height=96;
      const g=c.getContext('2d'),w=avatar.naturalWidth,h=avatar.naturalHeight,sz=Math.min(w,h);
      g.fillStyle='#edf1ff';g.fillRect(0,0,96,96);
      g.drawImage(avatar,(w-sz)/2,(h-sz)/2,sz,sz,0,0,96,96);
      const jpg=c.toDataURL('image/jpeg',0.82);
      if (jpg.startsWith('data:image/jpeg;base64,') && jpg.length<23000) out.avatar=jpg.slice(23);
    } catch (_) { /* Cross-origin avatars stay private. */ }
  }
  return out;
})
