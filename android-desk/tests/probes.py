from pathlib import Path
import shutil
import json
from playwright.sync_api import sync_playwright
src=Path('res/raw/card_probe.js').read_text()
with sync_playwright() as pw:
 browser=pw.chromium.launch(executable_path=shutil.which('google-chrome') or shutil.which('chromium'),headless=True)
 page=browser.new_page(viewport={'width':390,'height':790})
 html=''
 page.route('**/*',lambda r:r.fulfill(body='<meta charset=utf-8><style>body{font-size:14px}</style>'+html,content_type='text/html'))
 def check(label,body,want,site=0,origin='https://muse.ai/',image=False):
    global html
    html=body
    page.goto(origin)
    if origin.startswith('http:'):
        out=page.evaluate('((location)=>('+src.strip()+')('+str(site)+'))({origin:"http://muse.ai"})')
    else:
        assert page.url==origin
        out=page.evaluate(src.strip()+'('+str(site)+')')
    if image:assert out.pop('avatar').startswith('/9j/')
    if out!=want:raise AssertionError((label,out,want))
    print('PASS',label)
 yes={'state':'in'}
 u={'state':'unknown'}
 inside='<header><button aria-label="Account menu">A</button></header>'
 cn='<section><h2>本周用量</h2><span>本周已用 85%</span><p>1月3日重置</p><p>额外 7% · 余 157 亿个词元</p><div>视频生成额度 剩余 0 次</div></section>'
 en='<div role="dialog">Weekly usage 25% remaining · 8 video generations left · Additional tokens: 2,500 · Resets on January 3</div>'
 check('CN quotas and zero',inside+cn,dict(yes,used=85,video=0,reset='1月3日',extra='157亿'))
 check('EN remaining and separate amounts',inside+en,dict(yes,used=75,video=8,reset='January 3',extra='2500'))
 check('sign out overrides cached quota','<nav><button>登录</button></nav>'+cn,{'state':'out'})
 check('no login from title', '<h1>Welcome to Muse</h1>',u)
 check('AI display name',inside+'<div data-testid=assistant-name>蓝桉</div>',dict(yes,name='蓝桉'))
 check('avoid email',inside+'<div data-testid=assistant-name>me@example.test</div>',yes)
 check('explicit progressbar','<div role="progressbar" data-testid="weekly-usage" aria-valuenow="0" aria-valuemax="100" style="height:5px"></div>'+inside,dict(yes,used=0))
 check('hidden/profile and input excluded','<article>'+inside+en+'</article><input value="视频剩余 20 次"/><div style="opacity:0">'+cn+'</div><pre>'+en+'</pre>',u)
 check('use only explicit remaining','<div role=dialog>Video credits: 3. 12 video credits left. Used 3 videos. 额外用量 10% 后 50 次</div>'+inside,yes)
 check('no inferred videos',inside+'<div role=menu>额外词元剩余 0 · 本周已用 100%</div>',dict(yes,extra='0',used=100))
 check('ambiguous videos',inside+'<div role=dialog>2 videos left. 3 videos left</div>',yes)
 check('domain guard',inside+cn,None,origin='https://muse.ai.example.test/')
 check('secure pages only',inside+cn,None,origin='http://127.0.0.1:8765/')
 check('no auth-redirect checks',inside,None,origin='https://www.facebook.com/')
 check('non Muse status only',inside+cn,yes,site=1,origin='https://chatgpt.com/')
 check('no profile for another site',inside,None,site=0,origin='https://claude.ai/')
 check('profile thumbnail',inside+'<img alt="Muse avatar" src="data:image/svg+xml,%3Csvg xmlns=%22http://www.w3.org/2000/svg%22 width=%2220%22 height=%2220%22%3E%3Crect width=%2220%22 height=%2220%22 fill=%22red%22/%3E%3C/svg%3E">',yes,image=True)
 check('AI names distinct from platform',inside+'<span data-testid="muse-name">松果</span>'+en,dict(yes,name='松果',used=75,video=8,extra='2500',reset='January 3'))
 check('accessibility label and separate count',inside+'<div role="dialog" aria-label="Usage">10% used</div><div role=alert>Video generations remaining: 2</div>',dict(yes,used=10,video=2))
 check('no quota from a public page',cn,u)
 check('profile hint masked before return','<span data-testid="account-email">sample09@example.test</span>',dict(yes,hint="sam***09@example.test"))
 check('no mail from article or chat',inside+'<article><span data-testid="account-email">sample09@example.test</span></article>',yes)
 check('ambiguous account switcher','<div data-testid="account-menu">abc@example.test xyz@example.test</div>'+cn,dict(u,multi=True))
 check('labelled assistant in header',inside+'<header><span aria-label="AI 名字：茉莉">M</span></header>',dict(yes,name='茉莉'))
 check('credit is not a count',inside+'<div role="alert">3 video credits remaining</div>',yes)
 check('strict logged out page','<button>Log in</button><div data-testid="profile-email">ignored@example.test</div>',{'state':'out'})
 check('adjacent weekly usage and extra tokens',inside+'<section><h2>本周用量</h2>本周已用 31% · 额外词元 450 · 视频剩余 0 次 · 1月3日重置</section>',dict(yes,used=31,extra='450',video=0,reset='1月3日'))
 check('adjacent English indicators',inside+'<div role=dialog>Usage 45% used. Additional tokens: 120</div>',dict(yes,used=45,extra='120'))
 check('consumed extra not a balance',inside+'<div role=dialog>已用额外词元 100</div>',yes)
 check('credit and count labels',inside+'<div role=dialog>Weekly usage 100% used, 50 extra tokens left, 4 videos remaining</div>',dict(yes,used=100,extra='50',video=4))
 check('short video remaining label',inside+'<div role=status>视频 余 0 次</div>',dict(yes,video=0))
 check('account toolbar from an ordinary div','<header><div role="button" aria-label="账号中心"><span>example88@example.test</span></div></header>',dict(yes,hint='exa***88@example.test'))
 check('masked email in settings without account controls','<div role=dialog><h1>Settings</h1><span>sample17@example.test</span><p>Weekly allowance 19% used</p></div>',dict(yes,hint='sam***17@example.test',used=19))
 check('personal values can update without a login assertion','<div role=dialog><h2>设置</h2><div><span>每周限额</span> 已用 83%</div><div>还能生成 3 个视频</div></div>',dict(u,used=83,video=3))
 check('settings route generic markup','<main><div><div>本周用量 52％</div><div>额外词元 1,603</div></div></main>',dict(u,used=52,extra='1603'),origin='https://muse.ai/settings')
 check('named account without an email','<div data-testid="profile-name">秋叶</div>',dict(yes,user='秋叶'))
 check('SVG profile in navigation','<nav><div aria-label="打开账号菜单" role=button><svg role="img" aria-label="Profile picture"></svg></div></nav>',yes)
 check('customer ID not from a message','<article><div data-testid="user-name">Wrong</div></article><div role=log><header><span>alice@example.test</span></header></div>',u)
 check('weekly progress with custom maximum','<div role=dialog><h2>Settings</h2><div>Weekly usage <div role=progressbar style="height:6px" aria-valuenow="2" aria-valuemax="5"></div></div></div>',dict(u,used=40))
 check('private photo separate from name','<header><img alt="Your profile picture" width="30" height="30" src="data:image/svg+xml,%3Csvg xmlns=%22http://www.w3.org/2000/svg%22 width=%2230%22 height=%2230%22%3E%3Ccircle cx=%2215%22 cy=%2215%22 r=%2214%22 fill=%22green%22/%3E%3C/svg%3E"></header>',yes,image=True)
 check('separate profile signals and wrong site','<div data-testid="profile-name">Wrong</div>',None,origin='https://auth.muse.ai/')
 check('login flow returns to a page without a refresh','<header><button>Sign in</button></header>',{'state':'out'})
 page.evaluate("""() => {document.querySelector('header').innerHTML='<div role="button" aria-label="我的账号"><span>flow72@example.test</span></div>'}""")
 assert page.evaluate(src.strip()+'(0)')==dict(yes,hint='f***72@example.test')
 print('PASS SPA sign-in and account change')
 page.evaluate("""() => {document.querySelector('header').innerHTML='<button>登录</button>'}""")
 assert page.evaluate(src.strip()+'(0)')=={'state':'out'}
 print('PASS SPA signed out')
 check('compact account popover','<div class="profile-card"><div>orbit89@example.test</div></div>',dict(yes,hint='orb***89@example.test'))
 check('menu hidden by form','<div class="profile-menu"><input type=password><div>orbit89@example.test</div></div>',u)
 check('ignore profile in conversation','<article><div class="profile-menu"><div>person@example.test</div></div></article>',u)
 html='<header><span id="mail">orbit89@example.test</span><b id="name">松果</b></header><article><b id="chat">不读取</b></article><form><input id="input"></form>'
 page.goto('https://muse.ai/')
 def pick(ident,key):
    rect=page.locator('#'+ident).bounding_box()
    return page.evaluate(src.strip()+'(0,'+json.dumps({'pick':{'x':(rect['x']+rect['width']/2)/390,'y':(rect['y']+rect['height']/2)/790,'field':key}})+')')
 assert pick('mail','account')=={'hint':'orb***89@example.test'}
 assert pick('name','name')=={'name':'松果'}
 assert pick('chat','name')==None and pick('input','name')==None
 print('PASS manual selection, email masking, nickname, chat and form exclusion')
 app='https://app.muse.ai/'
 agent='orbit44'+'@muse.ai'
 dual='<div role="dialog"><h2>Settings</h2><div data-testid="account-email">river31@example.test</div><span data-testid="muse-email">'+agent+'</span><div>Weekly usage 42% used</div><span>视频剩余 0 次</span></div>'
 pair=dict(yes,hint='riv***31@example.test',agent='orb***44@muse.ai',used=42,video=0)
 check('application host distinguishes two labeled identities',dual,pair,origin=app)
 check('www host same profile',dual,pair,origin='https://www.muse.ai/')
 check('bare host same profile',dual,pair)
 check('app host lookalike',dual,None,origin='https://app.muse.ai.example.test/')
 check('app host on custom port',dual,None,origin='https://app.muse.ai:9104/')
 check('untrusted subdomain remains excluded',dual,None,origin='https://nested.app.muse.ai/')
 check('two login accounts cannot share a badge','<div role="menu"><span>river31@example.test</span><span>'+agent+'</span></div>'+cn,dict(u,multi=True),origin=app)
 check('clashing masked values do not merge','<div role="menu"><span>alpha01@example.test</span><span>alpine01@example.test</span></div>'+cn,dict(u,multi=True))
 check('explicit account picker takes precedence','<section data-testid="account-switcher">'+dual+'</section>',dict(u,multi=True))
 check('non Muse domains have no agent identity exception',dual.replace('@muse.ai','@example.test'),dict(u,multi=True))
 check('decline ambiguous pair during login',dual+'<header><button>登录</button></header>',dict(state='out'),origin=app)
 check('agent email separate from login evidence','<span data-testid="muse-email">'+agent+'</span>',dict(u,agent='orb***44@muse.ai'))
 check('account and agent field labels','<div role="dialog"><h2>设置</h2><span>登录邮箱：river31@example.test</span><span>Muse 邮箱：'+agent+'</span></div>',dict(yes,hint='riv***31@example.test',agent='orb***44@muse.ai'),origin=app)
 check('weekly video availability visible label',inside+'<span aria-label="本周还可生成视频 5 次">额度</span>',dict(yes,video=5),origin=app)
 check('zero video availability visible label',inside+'<span aria-label="还可生成视频 0 条">用量</span>',dict(yes,video=0),origin=app)
 check('dual profile and visible photo',dual.replace('<h2>', '<img width="32" height="32" src="data:image/svg+xml,%3Csvg xmlns=%22http://www.w3.org/2000/svg%22 width=%2232%22 height=%2232%22%3E%3Ccircle cx=%2216%22 cy=%2216%22 r=%2215%22 fill=%22blue%22/%3E%3C/svg%3E"><h2>'),pair,origin=app,image=True)
 check('hidden agent mailbox should not be returned',dual.replace('data-testid="muse-email"','hidden data-testid="muse-email"'),dict(yes,hint='riv***31@example.test',used=42,video=0),origin=app)
 browser.close()
