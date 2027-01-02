// The caller supplies the platform index. Only the foreground, top-level first-party page is eligible.
(function (site,options) {
  options=options||{};
  'use strict';
  const origins = [
    ['https://muse.ai','https://www.muse.ai','https://app.muse.ai'],
    ['https://chatgpt.com','https://www.chatgpt.com'],
    ['https://www.doubao.com','https://doubao.com'],
    ['https://chat.deepseek.com'],
    ['https://claude.ai']
  ];
  if (self !== top || !origins[site] || !origins[site].includes(location.origin) ||
      document.visibilityState !== 'visible' || document.readyState === 'loading') return null;
  const out = {};
  const excluded = '[data-testid*="chat-turn" i],[data-testid*="chat-history" i],[data-testid*="conversation-list" i],[data-testid*="thread-list" i],[data-testid*="composer" i],[role="textbox"],article,[role=log],[role=feed],pre,code,blockquote,[contenteditable]:not([contenteditable=false]),input,textarea,select,script,style,iframe,[inert],[hidden],[aria-hidden=true],[data-message-id],[data-message-author-role],[data-testid*="message" i],[class*="chat-message" i],[class*="conversation-turn" i]';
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
  const controls = visible('header [role=button],aside [role=button],nav [role=button],[role=banner] [role=button],[role=navigation] [role=button],[role=menu] [role=button],[role=dialog] [role=button],button[title],[aria-haspopup=menu],[data-testid="profile-menu-button"],[data-testid="user-menu-button"],[role=button][title],header button,nav button,aside button,[role=menuitem],button[aria-label],a[aria-label],button[data-testid],[role=button][aria-label],a[href*="login"],a[href*="sign-in"],form button,main button,body > button',90);
  let account=false, signin=false, avatar=null;
  const profileRoots=new Set();
  const accountTerms=/^(?:(?:open |show |your |my )?(?:account|profile|user) (?:menu|settings|options)|my profile|manage accounts?|switch accounts?|accounts center|view (?:your |my )?profile|sign out|log out|(?:我的|打开|查看|管理|切换)?(?:账号|帐号|账户|帐户)(?:设置|菜单|中心|选项|列表)|切换(?:账号|帐号|账户|帐户)|查看个人资料|退出登录|登出|个人主页|个人资料设置|個人檔案功能表|帳號管理|登出帳號)$/i;
  const profilePic=/^(?:profile (?:photo|picture|image)|(?:your |my |account |user |muse |assistant )?(?:avatar|profile picture|profile photo)|(?:你的|我的|个人|用户|帐户|账户|账号|AI |Muse )?(?:头像|頭像|个人资料照片|大头贴)|個人檔案相片)(?=$|[ :：,，])/i;
  const ptag=/^(?:account|user|profile|personal|accounts)[-_](?:profile[-_]?)?(?:avatar|photo|picture|button|menu|menu-button|dropdown|selector|settings|profile|account|info|details|email|name|display-name|popover)$/i;
  const looksLikeLogin=/^(?:login|sign[- ]?in|log[- ]?in|继续登录|重新登录|登录|登入|登录或注册|註冊或登入|登入或註冊|立即登录|使用其他账号登录)(?: (?:with|to) (?:Meta|Muse|Facebook|Instagram|Google|email))?$/i;
  for (const el of controls) {
    const tag = el.getAttribute('data-testid') || '';
    const labels=[caption(el),words(el,64)];
    const marked=labels.some(t=>accountTerms.test(t))||ptag.test(tag);
    if(marked){account=true;profileRoots.add(el);}
    if(labels.some(t=>looksLikeLogin.test(t)))signin=true;
    if (/^(?:accounts-profile-button|profile-menu-button|account-menu-button|user-menu-button|user-profile-button)$/i.test(tag) ||
        labels.some(x=>/^(?:log ?out|sign ?out|my account|(?:open |your |my )?(?:user|account|profile) menu|manage (?:my |your )?account|个人资料菜单|个人账户菜单|个人账号菜单|帐户菜单|账户菜单|账号菜单|打开个人资料菜单|打开用户菜单|退出登[录入]|登出|管理我的账号|我的账户|我的账号)$/i.test(x))) {
      account = true;profileRoots.add(el);
      const img = el.querySelector('img');
      if (shown(img)) avatar=img;
    }
    if (labels.some(x=>/^(?:log ?in|sign ?in|log in to (?:muse|chatgpt|claude|deepseek)|sign in to continue|登录|登入|重新登录|立即登录|登录或注册|登录\s*\/\s*注册|注册或登录)$/i.test(x))) signin=true;
  }
  if(navigator.onLine===false)return {state:'error'};
  if(signin)return {state:account?'unknown':'out'};
  if(site!==0)return {state:account?'in':'unknown'};
  // Read only small identity components. Never inspect cookies, form values or whole-page text.
  const inSettings=/^\/(?:[^/]+\/)?(?:settings|account|profile|usage)(?:\/|$)/i.test(location.pathname||'');
  const titleIsSettings=/^(?:settings|my account|account settings|profile settings|personal information|account|my profile|usage settings|设置|帳戶設定|設定|个人信息|个人资料|账户设置|账号设置|我的账户|我的账号|用量详情|使用情况)$/i;
  const areas=visible('nav,header,aside,[role=banner],[role=navigation],[role=menu],[role=dialog],dialog,[data-testid*="settings" i],[data-testid*="account" i],[data-testid*="profile" i],[data-testid*="user-" i],[data-testid*="avatar" i],[aria-label="设置"],[aria-label="Settings" i],[aria-label="Account" i],[aria-label="个人资料"],[aria-label="我的账号"],[class~="account-menu" i],[class~="profile-card" i],[class~="profile-menu" i],[class~="settings-panel" i]',50);
  const personalAreas=new Set(),settings=new Set();
  for(const e of areas){
    if(e.querySelector('input[type=password]'))continue;
    const t=e.getAttribute('data-testid')||'';
    const head=e.querySelector('h1,h2,h3,[role=heading]');
    const setting=titleIsSettings.test(caption(e))||/^(?:settings|profile-settings|account-settings)(?:-panel|-page|-dialog)?$/i.test(t)||
        (head&&titleIsSettings.test(words(head,48)));
    if(e.matches('[class~="settings-panel" i]'))settings.add(e);
    if(e.matches('[class~="account-menu" i],[class~="profile-menu" i],[class~="profile-card" i]'))personalAreas.add(e);
    if(setting)settings.add(e);
    if(setting||ptag.test(t)||profileRoots.has(e)||accountTerms.test(caption(e))||e.matches('[role=menu],header,[role=banner]'))personalAreas.add(e);
    if(ptag.test(t))profileRoots.add(e);
  }
  if(inSettings)for(const e of visible('main,[role=main],section',6)){settings.add(e);personalAreas.add(e);}
  for(const el of visible('h1,h2,[role=heading]',18)){
    if(!titleIsSettings.test(words(el,45)))continue;
    const container=el.closest('[role=dialog],dialog,[role=menu],section,[role=region],main,[role=main]')||el.parentElement;
    if(container&&!/^(BODY|HTML)$/.test(container.tagName)){settings.add(container);personalAreas.add(container);}
  }
  for(const el of profileRoots)personalAreas.add(el);
  const seenOnPage=new Set(),shortIds=new Set(),nicknames=new Set(),agentIds=new Set(),personalIds=new Set();
  const dedicatedAgent='[data-testid="muse-email"],[data-testid="assistant-email"],[data-testid="agent-email"],[aria-label="Muse email" i],[aria-label="Muse 邮箱"]';
  const dedicatedOwner='[data-testid="account-email"],[data-testid="profile-email"],[data-testid="user-email"],[aria-label="Account email" i],[aria-label="账号邮箱"],[aria-label="账户邮箱"]';
  function readMail(text,kind){
    const m=clean(text).match(/(?:^|[\s<（(：:,，])([a-z0-9._+\-]{1,64})@([a-z0-9.-]{1,63}\.[a-z]{2,15})(?=$|[\s>）),，])/ig)||[];
    for(const item of m){
      const [part,dom]=item.trim().replace(/^[<（(：:,，]/,'').toLowerCase().split('@');
      if(!part||!dom)continue;
      seenOnPage.add(part+"@"+dom);
      const masked=part.slice(0,part.length>6?3:1)+'***'+(part.length>3?part.slice(-2):'')+'@'+dom;
      shortIds.add(masked);
      if(kind==='agent'&&dom==='muse.ai')agentIds.add(masked);
      if(kind==='owner')personalIds.add(masked);
    }
  }
  function nickname(name){
    name=clean(name);
    if(!name||titleIsSettings.test(name)||profilePic.test(name)||accountTerms.test(name)||looksLikeLogin.test(name)||
        /^(?:muse|settings|menu|profile|account|user|avatar|account center|聊天|菜单|头像|账号|用户|消息|个人资料|我的|首页|新对话|管理账号|设置|对话|切换账号|更多|帮助|主页|导航|发送|使用情况|订阅|免费|升级|用量|登录|退出)$/i.test(name))return;
    if(name.length<=32&&!/[<>=\/\\:%：\r\n]|\d{5}/.test(name)&&!name.slice(1).includes('@'))nicknames.add(name);
  }
  // Explicit one-tap selection on the foreground page. Only the selected, visible
  // identity field can return a short name or an already masked address.
  if(options.pick){
    if(site!==0||document.querySelector('input[type=password]')||navigator.onLine===false)return null;
    const pick=options.pick, viewport=window.visualViewport;
    if(!(pick.x>=0&&pick.y>=0&&pick.x<1&&pick.y<1))return null;
    const el=document.elementFromPoint(pick.x*(viewport?viewport.width:innerWidth),pick.y*(viewport?viewport.height:innerHeight));
    if(!shown(el)||el.closest('form,[role=search],a[href*="login"],[data-testid*="history" i], [role=tree]')||
       el.querySelector('input,textarea,button,article,iframe,[contenteditable]')||el.childElementCount>2||
       el.getBoundingClientRect().height>104)return null;
    const text=words(el,90);
    if(!text||/password|secret|token|verification|验证码|密码|密钥|口令|授权码|登录码/i.test(text))return null;
    if(pick.field==='account'){
      readMail(text);
      return seenOnPage.size===1&&shortIds.size===1?{hint:Array.from(shortIds)[0]}:null;
    }
    if(pick.field==='name'&&text.length<=24&&/^[\p{L}\p{N} ·._-]+$/u.test(text)&&!/\d{5}/.test(text)){
      nickname(text);
      return nicknames.size===1?{name:Array.from(nicknames)[0]}:null;
    }
    return null;
  }
  const identityFields=visible('[data-testid="account-email"],[data-testid="user-email"],[data-testid="profile-email"],[aria-label="Account email" i],[aria-label="账号邮箱"],[aria-label="账户邮箱"],[data-testid="account-menu"],[data-testid="profile-menu"],[role="menu"][aria-label="Account menu" i]',14);
  for(const el of identityFields){
    if(el.closest('form')||el.querySelector('input[type=password]'))continue;
    const kind=el.matches(dedicatedOwner)?'owner':'';
    readMail(words(el,260),kind);readMail(caption(el),kind);
  }
  for(const el of visible(dedicatedAgent,6)){
    if(el.closest('form')||el.querySelector('input[type=password]'))continue;
    readMail(words(el,92),'agent');readMail(caption(el),'agent');
  }
  for(const el of visible('[data-testid="user-name"],[data-testid="user-display-name"],[data-testid="account-name"],[data-testid="profile-name"],[data-testid="profile-display-name"],[aria-label="Account name" i],[aria-label="用户名"],[aria-label="账号昵称"]',10)){
    const name=words(el,64);if(name.includes('@')&&!name.startsWith('@'))readMail(name);else nickname(name);
    if(nicknames.size===1)account=true;
  }
  for(const area of Array.from(personalAreas).slice(0,24)){
    if(area.querySelector('input[type=password]'))continue;
    readMail(caption(area));
    if(profileRoots.has(area))readMail(words(area,280));
    const fields=visible('div,p,small,span,bdi,strong,[dir=auto],[role=menuitem],[role=button],button,h2,h3,h4,[aria-label*="@"]',75,area);
    for(const field of fields){
      if(field.childElementCount>3||field.closest('[data-testid*="history" i], [role=tree]'))continue;
      const t=words(field,96);
      if(!t)continue;
      if(t.includes('@')){
        if(/^@[\w.-]{1,28}$/.test(t))nickname(t);
        else {
          const agent=/^(?:(?:your )?(?:muse|assistant|agent)(?:['’]s)?\s*(?:email(?: address)?|邮箱(?:地址)?|电子邮件)|助手邮箱)\s*[:：\s]/i.test(t);
          const owner=/^(?:account email|signed in as|login email|登录邮箱|个人邮箱|当前账户|账号邮箱|当前账号)\s*[:：\s]/i.test(t);
          readMail(t,agent?'agent':owner?'owner':'');
        }
      }
      const named=t.match(/^(?:username|account name|signed in as|logged in as|用户名|账户名称|账号昵称|昵称|当前账号|当前账户)\s*[:：]?\s+(.{1,32})$/i);
      if(named)nickname(named[1]);
      if(accountTerms.test(t)||/^(?:退出登录|登出|sign out|log out)$/i.test(t))account=true;
    }
  }
  if(nicknames.size===1){out.user=Array.from(nicknames)[0];if(out.user.startsWith('@')&&settings.size)account=true;}
  // A current account photo is different from a logo or an image in a conversation.
  const profileCandidates=[];
  for(const pic of visible('img[alt],img[aria-label],[role=img][aria-label],svg[aria-label],[data-testid*="avatar" i],[data-testid*="profile-picture" i],[aria-label*="头像"]',55)){
    const label=caption(pic),id=pic.getAttribute('data-testid')||'';
    const container=pic.closest('header,nav,aside,[role=banner],[role=navigation],[role=menu],[role=dialog],button,[role=button],[aria-haspopup=menu]');
    const explicit=/^(?:your |my |user |account )profile (photo|picture)|^(?:你的|我的|个人|账号|账户|用户)头像|^(?:你的|我的)个人资料照片/i.test(label)||ptag.test(id);
    const photoOf=label.match(/^(?:profile picture of |profile photo of )(.{1,32})$|^(.{1,32})(?:的头像|的个人资料照片|['’]s profile picture)$/i);
    if(explicit||((profilePic.test(label)||photoOf)&&container)){
      profileCandidates.push(pic);
      if(explicit||photoOf&&container&&container.matches('button,[role=button],[aria-haspopup=menu]'))account=true;
      if(photoOf&&container)nickname(photoOf[1]||photoOf[2]);
    }
  }
  if(!avatar&&profileCandidates.length===1)avatar=profileCandidates[0];
  for(const el of Array.from(profileRoots)){
    const img=el.querySelector('img,svg image,[style*="background-image"],[role=img]');
    if(!avatar&&shown(img))avatar=img;
    if(shown(img)&&!el.querySelector('input')&&words(el,80).includes('@'))readMail(words(el,80));
  }
  // A named Muse mailbox is a separate identity from the owner's login address.
  // An unlabelled account chooser is intentionally ambiguous, even if one address ends in @muse.ai.
  const agent=agentIds.size===1?Array.from(agentIds)[0]:'';
  const chooser=visible('[data-testid*="account-switch" i],[data-testid*="account-picker" i],[aria-label="Switch account" i],[aria-label="Switch accounts" i],[aria-label="切换账号"],[role=listbox]',8).length>0;
  const dual=shortIds.size===2&&agent&&personalIds.size===1&&!personalIds.has(agent)&&!chooser;
  if(seenOnPage.size!==shortIds.size||(shortIds.size>1&&!dual))return {state:'unknown',multi:true};
  if(dual){out.hint=Array.from(personalIds)[0];out.agent=agent;account=true;}
  else if(shortIds.size===1){
    const only=Array.from(shortIds)[0];
    if(agent&&!personalIds.has(agent)){out.agent=agent;}
    else {out.hint=only;account=true;}
  }
  for(const area of personalAreas){
    if(!area.matches('[class~="account-menu" i],[class~="profile-menu" i],[class~="profile-card" i],[data-testid="profile-menu"],[data-testid="account-menu"],[role=menu]')&&!settings.has(area))continue;
    const pics=visible('img,[role=img],[style*="background-image"],canvas,svg image',6,area);
    if(pics.length===1&&out.hint&&!avatar&&area.querySelector(dedicatedOwner))avatar=pics[0];
    else if(pics.length===1&&out.hint&&!avatar&&!settings.has(area))avatar=pics[0];
  }
  if(nicknames.size===1)out.user=Array.from(nicknames)[0];
  // Muse usage is independent of video generation counts.
  const panels = new Set(visible('[aria-label*="video generation" i],[aria-label*="videos left" i],[aria-label*="视频剩余"],[aria-label*="生成视频"],[aria-label*="视频生成"],[aria-label*="额外词元"],[aria-label*="extra tokens" i],[aria-label*="weekly limit" i],[data-testid*="usage" i],[data-testid*="quota" i],[data-testid*="limit" i],[data-testid*="balance" i],[aria-label*="usage" i],[aria-label*="quota" i],[aria-label*="用量"],[aria-label*="额度"],[role="status"],[role="alert"],[role=progressbar],progress,[role=dialog],[role=menu],dialog',28));
  const headers = visible('h1,h2,h3,h4,[role=heading],legend',30);
  for(const e of headers) {
    if(/^(?:my usage|usage(?: limits?| information)?|weekly (?:limit|usage)|additional tokens|video (?:usage|generations?|limits?)|用量|使用情况|本周用量|每周用量|剩余额度|视频生成额度|视频生成次数|额外词元|额外用量)$/i.test(words(e,40))){
      const area = e.closest('section,fieldset,[role=region]') || e.parentElement;
      if (area && !/^(?:BODY|MAIN|HTML)$/.test(area.tagName)) panels.add(area);
    }
  }
  const areaWords=/(?:weekly (?:usage|allowance|limit)|usage this week|tokens (?:used|remaining)|additional tokens|videos? (?:remaining|left|generation)|video credits|本周|每周|用量|使用情况|视频生成|生成视频|视频剩余|额外词元|额外用量|周限额|额度重置)/i;
  for(const section of settings){
    if(!shown(section))continue;
    panels.add(section);
    for(const item of visible('section,[role=region],[role=progressbar],progress,[aria-valuenow],span,[dir=auto],p,h3,h4,div',145,section)){
      if(item.childElementCount>2)continue;
      let t=caption(item)||words(item,110);
      if(!areaWords.test(t))continue;
      let parent=item;
      for(let n=0;n<3&&parent&&section.contains(parent);n++,parent=parent.parentElement){
        if(panels.size<60&&parent.childElementCount<=12)panels.add(parent);
        if(parent===section)break;
      }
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
    s=clean(s.replace(/％/g,'%').replace(/(?:周使用量|本周使用情况|每周用量上限|每周用量限额|本周限额|每周限额)/g,'本周用量'));
    let wm=s.match(/(?:^|[|·\s])(?:you['’]ve used|you have used|used)\s+(\d{1,3}(?:\.\d+)?)%\s+of (?:your |the )?(?:weekly|week['’]s) (?:allowance|limit|usage)|已(?:经)?(?:使用|用了|用掉|消耗)(?:了)?\s*(?:本周|每周)(?:的)?(?:用量|额度|限额)?(?:的)?\s*(\d{1,3}(?:\.\d+)?)\s*%/i);
    if(wm&&+(wm[1]||wm[2])<=100)record('used',+(wm[1]||wm[2]));
    const balance=/(?:本周|今天|今日)?(?:视频生成|生成视频)(?:次数|数量|额度)?\s*(?:还可用|可用|还剩|剩余|余)\s*[:：]?\s*(\d{1,6})\s*次(?!\s*[/／])|(?:本周|今天|今日)?(?:还可|还能|可再)生成视频\s*[:：]?\s*(\d{1,6})\s*(?:次|个|条|段)(?!\s*[/／])|(?:you have |you've got )?(\d{1,6})\s+(?:more )?(?:video generations?|videos?)\s+(?:left|remaining)\s+(?:today|this week)/ig;
    let found;
    while((found=balance.exec(s))){
      if(!/[\d.,，/]/.test(s[found.index-1]||''))record('video',+(found[1]||found[2]||found[3]));
    }
    const vid=s.match(/(?:还能生成|还可以生成|可再生成|今天还可生成|本周还可生成)\s*(\d{1,6})\s*(?:条|次|个|段|部)?\s*视频|(?:视频(?:生成)?(?:额度|次数)?)\s*[:：]?\s*(\d{1,6})\s*次(?:可用|剩余)|(?:you can (?:still )?(?:generate|create|make))\s+(\d{1,6})\s+more videos?/i);
    if(vid)record('video',+(vid[1]||vid[2]||vid[3]));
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
  for(const bar of visible('[role=progressbar],progress,[aria-valuenow]',12)){
    const parent=bar.parentElement;
    const context=clean(caption(bar)+' '+(parent&&parent.tagName!=='BODY'?words(parent,150):''));
    if(!/(?:weekly (?:usage|allowance|limit)|本周用量|每周用量|本周限额|本周已用)/i.test(context)||/额外|视频|extra|additional|video/i.test(context))continue;
    const now=bar.getAttribute('aria-valuenow')||bar.getAttribute('value'),max=bar.getAttribute('aria-valuemax')||bar.getAttribute('max');
    if(now!=null&&max!=null&&/^\d+(?:\.\d+)?$/.test(now)&&+max>0&&+now<=+max){
      const pct=Math.round(10000*(+now/+max))/100;
      record('used',/remaining|剩余|还剩|left/i.test(context)?Math.round((100-pct)*100)/100:pct);
    }
  }
  for (const key of ['used' ,'extra','video','reset']) if (candidates[key]!=null) out[key]=candidates[key];
  // Quota copy from a marketing or help page does not identify a signed-in user.
  const personal=visible('[data-testid="account-usage"],[data-testid="usage-settings"],[data-testid="weekly-usage"],[aria-label="Your usage" i],[aria-label="我的用量"]',4);
  if (personal.length && (out.used!=null || out.extra!=null || out.video!=null)) account=true;
  const specific=settings.size>0||inSettings||personal.length>0||options.wasIn===true;
  if(!account&&!specific){
    delete out.used;delete out.extra;delete out.video;delete out.reset;
  }
  out.state=account?'in':'unknown';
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
  const portraits=visible('header [class~="muse-avatar"],header [class~="assistant-avatar"],nav [class~="muse-avatar"],header [aria-label="Muse avatar" i],img[data-testid="muse-avatar"],[data-testid="assistant-avatar"] img,img[data-testid="assistant-avatar"],[data-testid="muse-avatar"] img,img[alt="Muse avatar" i],img[alt="AI 头像"],img[alt="Muse 头像"]',4);
  if(portraits.length===1)avatar=portraits[0];
  if (!avatar) avatar=visible('img[data-testid="profile-avatar"],img[alt="Profile picture" i],img[alt="Your profile picture" i],img[alt="个人头像"]',3)[0];
  if(avatar&&avatar.querySelector&&shown(avatar.querySelector("img")))avatar=avatar.querySelector("img");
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
  // Geometry only for the visible, unoccluded, labelled avatar. No URLs, text or arbitrary page capture.
  if(!out.avatar&&avatar&&shown(avatar)&&options.bounds&&avatar!==document.body){
    const el=avatar.querySelector('img,svg image,[style*="background-image"]')||avatar;
    const r=el.getBoundingClientRect(), x=r.left+r.width/2,y=r.top+r.height/2;
    const at=document.elementFromPoint(x,y);
    const painted=el.tagName==='IMG'?el.complete&&el.naturalWidth>0:
      (el.tagName.toLowerCase()==='image'||getComputedStyle(el).backgroundImage!=='none'||el.matches('canvas'));
    if(painted&&at&&(el===at||el.contains(at)||at.contains(el))&&r.width>=16&&r.height>=16&&r.width<=152&&r.height<=152&&
       r.width/r.height>0.76&&r.width/r.height<1.32&&r.left>=0&&r.top>=0&&r.right<=innerWidth&&r.bottom<=innerHeight&&
       (!window.visualViewport||Math.abs(window.visualViewport.scale-1)<0.03)){
      out.box=[r.left/innerWidth,r.top/innerHeight,r.right/innerWidth,r.bottom/innerHeight];
    }
  }
  return out;
})
