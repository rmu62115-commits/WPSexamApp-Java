// 通用界面及账号登录
const $ = (q,root=document)=>root.querySelector(q);
const $$ = (q,root=document)=>Array.from(root.querySelectorAll(q));
const app=$('#app'), dialog=$('#dialog');
const icons={
 user:'M20 21v-2a6 6 0 0 0-6-6h-4a6 6 0 0 0-6 6v2M16 7a4 4 0 1 1-8 0 4 4 0 1 1 8 0',
 clock:'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0M12 6v6l4 2',plus:'M12 5v14M5 12h14',
 exit:'M10 3H4v18h6M10 12h12m-5-5 5 5-5 5',
 lock:'M6 10h12a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2Zm1 0V7a5 5 0 0 1 10 0v3M12 14v3',
 search:'M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0Zm-2 5 6 6',
 down:'M6 9l6 6 6-6', right:'M5 12h14m-6-6 6 6-6 6',left:'M19 12H5m6 6-6-6 6-6',close:'M6 6l12 12M6 18 18 6',
 upload:'M12 16V3m-5 5 5-5 5 5M3 15v5h18v-5',
 download:'M12 3v13m-5-5 5 5 5-5M3 15v5h18v-5',
 file:'M5 3h9l5 5v13H5zM14 3v6h5M9 13h6m-6 4h4',
 desk:'M3 3h18v14H3zM8 21h8m-4-4v4M6 11h3l2-4 3 7 2-4h2',
 book:'M12 6Q7 3 2 5v14q5-2 10 1 5-3 10-1V5q-5-2-10 1v14',
 users:'M16 21v-2a6 6 0 0 0-6-6H8a6 6 0 0 0-6 6v2M13 7a4 4 0 1 1-8 0 4 4 0 1 1 8 0M17 4a4 4 0 0 1 0 7m1 3q4 1 4 6',
 chart:'M3 4v17h18M8 16v-5m5 5V4m5 12V8',
 refresh:'M3 12a9 9 0 0 1 15-6l3 3m-6 0h6V3M21 12a9 9 0 0 1-15 6l-3-3m6 0H3v6',
 copy:'M8 8h13v13H8zM4 16H3V3h13v1',
 check:'M5 12l4 5L20 6', medal:'M19 9a7 7 0 1 1-14 0 7 7 0 1 1 14 0M8 15l-1 7 5-2 5 2-1-7',
 flag:'M5 21V4q4-2 7 0t7 0v10q-4 2-7 0t-7 0',
 info:'M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0M12 11v6m0-10v.1',
 folder:'M2 6a2 2 0 0 1 2-2h6l2 3h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2zM2 10h20',
 sheet:'M3 4h18v16H3zM3 10h18M3 15h18M10 4v16',
 slide:'M3 4h18v13H3zM12 17v4m-5 0 5-4 5 4M10 8l5 3-5 3z',
};
const I=(key,size=18)=>`<svg aria-hidden="true" width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="${icons[key]}"/></svg>`;
const modules={CHOICE:'选择题',FILE:'文件操作',WORD:'WPS 文字',SHEET:'WPS 表格',SLIDE:'WPS 演示'};
const moduleIcon={CHOICE:'check',FILE:'folder',WORD:'file',SHEET:'sheet',SLIDE:'slide'};
const roles={STUDENT:'学生',TEACHER:'教师'};
const h=v=>String(v??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const pad=n=>String(n).padStart(2,'0');
const fmt=(ms,sec=false)=>{
 if(!ms) return '—';
 const d=new Date(ms);
 return `${d.getFullYear()}-${pad(d.getMonth()+1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}${sec?':'+pad(d.getSeconds()):''}`;
};
const num=x=>x==null?'—':Number(Number(x).toFixed(1));
const timeLeft=ms=>{
 const s=Math.ceil(Math.max(ms,0)/1000);
 return [Math.floor(s/3600),Math.floor(s/60)%60,s%60].map(pad).join(':');
};
const sum=(rows,key)=>rows.reduce((n,row)=>n+(Number(row[key])||0),0);
const mod=r=>r.type.split('_')[0];
const tag=(s,color='')=>`<span class="tag ${color}">${h(s)}</span>`;
const tags=arr=>`<span class="tags">${arr.map(m=>tag(modules[m],m)).join('')}</span>`;
const opt=(v,s,sel='')=>`<option value="${h(v)}" ${String(v)===String(sel)?'selected':''}>${h(s)}</option>`;
const opts=(obj,sel)=>Object.entries(obj).map(([v,s])=>opt(v,s,sel)).join('');
const btn=(key,title,icon='',cl='',extra='')=>`<button type="button" data-op="${key}" class="btn ${cl}" ${extra}>${icon?I(icon):''}${title}</button>`;
const link=(path,title,icon='',cl='',attr='')=>`<a href="${path}" class="btn ${cl}" ${attr}>${icon?I(icon):''}${title}</a>`;
const input=(name,title,extra='',value='')=>`<label>${h(title)}<input name="${name}" value="${h(value)}" ${extra}></label>`;
const brand=`<div class="brand"><img src="/logo.svg" alt="" width="35" height="35">WPS 技能考核</div>`;
const heading=(title,desc,actions='')=>`<div class="heading"><div><h1>${h(title)}</h1><p>${h(desc)}</p></div><div class="row">${actions}</div></div>`;
const empty=(label='暂无数据',detail='')=>`<div class="empty">${I('file',32)}<b>${h(label)}</b>${h(detail)}</div>`;
const note=(content,cl='')=>`<div class="note ${cl}">${I('info')}<div>${content}</div></div>`;
const metrics=arr=>`<div class="metrics">${arr.map(([k,t,v,color='',unit=''])=>`<div><span class="symbol ${color}">${I(k,23)}</span><div><p>${h(t)}</p><strong>${h(v)}</strong> ${h(unit)}</div></div>`).join('')}</div>`;
const progress=(n,d,cl='')=>`<span class="progress ${cl}"><i style="width:${d?Math.min(100,n/d*100):0}%"></i></span>`;
const table=(heads,rows,msg)=>rows.length?`<div class="tablewrap"><table><thead><tr>${heads.map(x=>`<th>${h(x)}</th>`).join('')}</tr></thead><tbody>${rows.join('')}</tbody></table></div>`:empty(msg);
const search=placeholder=>`<div class="search">${I('search')}<input type="search" id="search" placeholder="${h(placeholder)}" aria-label="${h(placeholder)}"></div>`;
let user, routeId=0, ticker, clockOffset=0, toastTimer;
const student=()=>user?.role==='STUDENT';
let entry;
const localOnly=url=>/^https?:\/\/(127\.|localhost|\[::1\])/.test(url);
const now=()=>Date.now()+clockOffset;
const go=where=>location.hash.slice(1)===where?navigate():location.hash=where;
const alive=key=>key===routeId;
const activate=(id,fn,root=app)=>{const el=$(`[data-op="${id}"]`,root); if(el) el.onclick=fn};
function toast(msg){
 const el=$('#toast'); el.textContent=msg; el.classList.add('show');
 clearTimeout(toastTimer);toastTimer=setTimeout(()=>el.classList.remove('show'),3800);
}
function popup(title,body,wide=false){
 dialog.className=wide?'wide':'';
 dialog.innerHTML=`<div class="dialog-title"><h2 id="dialog-title">${h(title)}</h2>${btn('dismiss', '', 'close','plain','aria-label="关闭"')}</div><div class="dialog-body">${body}</div>`;
 activate('dismiss',()=>dialog.close(),dialog);
 if(!dialog.open) dialog.showModal();
 dialog.scrollTop=0;
}
const errBox='<div class="error" role="alert"></div>';
const foot=(label='确定',cancel='取消')=>`${errBox}<div class="actions">${btn('cancel',cancel)}<button class="btn primary">${label}</button></div>`;
function submitForm(form,action){
 activate('cancel',()=>dialog.close(),form);
 form.onsubmit=async event=>{
  event.preventDefault();
  const button=event.submitter||$('button:not([type=button])',form);
  if(button.disabled)return;
  button.disabled=true;
  const err=$('.error',form);
  if(err)err.textContent='';
  try{await action(Object.fromEntries(new FormData(form)),form)}
  catch(e){if(err)err.textContent=e.message;else toast(e.message)}
  finally{button.disabled=false}
 };
}
function confirmBox(title,body,label,fn){
 popup(title,`<form>${body}${foot(label)}</form>`);
 submitForm($('form',dialog),async()=>{await fn();dialog.close()});
}
function network(state){
 $$('.network').forEach(el=>{el.classList.toggle('down',!state);el.textContent=state?(liveReady?'实时连接':'定时同步'):'连接中断'});
}
async function api(path,data,headers={},quiet=false,method='GET'){
 const config={headers,cache:'no-store',method};
 if(data!==undefined){
  config.method='POST';
  if(data instanceof FormData) config.body=data;
  else {headers['Content-Type']='application/json';config.body=JSON.stringify(data)}
 }
 const ctrl=new AbortController(); config.signal=ctrl.signal;
 const stop=setTimeout(()=>ctrl.abort(),data instanceof FormData?60000:15000);
 try{
  const r=await fetch('/api'+path,config);
  network(true);
  const resp=await r.json().catch(()=>null);
  if(!r.ok){
   if(r.status===401&&user&&!quiet&&!current){
    user=null; location.hash=''; navigate();
   }
   const err=new Error(resp?.message||`请求失败（${r.status}）`);
   err.status=r.status;throw err;
  }
   const serverNow=resp?.now || resp?.exam?.now || (path==='/exams' && resp?.[0]?.now);
   if(serverNow)clockOffset=serverNow-Date.now();
  return resp;
 }catch(e){
  if(e.status)throw e;
  network(false);throw new Error('暂时无法连接考核服务，请检查机房网络后重试。');
 }finally{clearTimeout(stop)}
}
async function copyAddress(url){
 try{await navigator.clipboard.writeText(url);toast('已复制学生端地址')}
 catch{toast('请选中学生端地址后复制')}
}
function login(){
 const teacher=entry.role==='TEACHER',title=teacher?'教师登录':'学生登录';
 const local=localOnly(entry.studentUrl);
 document.title=title+' · WPS 技能考核';
 app.innerHTML=`<main class="login">
  <section class="welcome">
   ${brand}
   <div class="intro"><div class="eyebrow"><i></i>校园机房 · ${roles[entry.role]}端</div><h1>办公技能实操考核</h1>
    <p>${teacher?'向全班广播考试，或点对点下发给指定学生。':'接收教师下发的考试，交卷后查看成绩和评分明细。'}</p>
   </div>
   <img src="/desk.svg" class="desk" alt="文件夹和三种办公文档环绕着笔记本电脑">
  </section>
  <section class="login-side">
   <div class="login-form">
    ${brand}
    <h2>${title}</h2><p>${teacher?'使用教师账号和密码进入考场管理。':'请填写班级名册中的学号和姓名。'}</p>
    ${teacher?`<div class="service-box">
      <div class="between"><b>${I('desk')} ${local?'本机服务已启动':'机房服务已启动'}</b>
      ${btn('copyRoom','复制地址','copy','plain')}</div>
      <small>学生端地址${local?' · 仅限本机访问':''}</small>
      <a class="room-url" href="${h(entry.studentUrl)}" target="_blank" rel="noopener noreferrer">${h(entry.studentUrl)}</a>
    </div>`:''}
    <form class="unified">
      ${teacher?input('username','教师账号','placeholder="请输入教师账号" autocomplete="username" maxlength="50" required'):
                input('username','学号','placeholder="请输入学号" autocomplete="username" maxlength="50" required')}
      ${teacher?`<label>密码<div class="secret"><input type="password" name="credential" autocomplete="current-password" placeholder="请输入密码" maxlength="72" required><button type="button" data-op="reveal">显示</button></div></label>`:
                input('credential','姓名','placeholder="请输入姓名" autocomplete="off" maxlength="100" required')}
      <small id="typingHint" role="status" hidden></small>
      ${errBox}
      <button class="btn primary full">登录${roles[entry.role]}端 ${I('right')}</button>
    </form>
    <div id="demoLogins" hidden></div>
    <div class="loginhelp">${I('info',16)}${teacher?'双击“启动教师端.cmd”即可一键启动机房服务。':'若无法登录，请向教师核对学号和姓名。'}</div>
   </div>
  </section>
 </main>`;
 const key=routeId;
 const form=$('form.unified'),credential=form.elements.credential,hint=$('#typingHint');
 activate('copyRoom',()=>copyAddress(entry.studentUrl));
 activate('reveal',()=>{
  credential.type=credential.type==='password'?'text':'password';
  $('[data-op=reveal]').textContent=credential.type==='text'?'隐藏':'显示';
 });
 const hints=event=>{
  const value=credential.value;
  const tip=value!==value.trim()?'注意，输入内容前后有空格。':value.includes('＠')?'检测到全角 ＠，请确认密码是否使用英文半角 @。':
    event?.getModifierState?.('CapsLock')?'大写锁定已打开，密码区分大小写。':'';
  hint.textContent=tip;hint.hidden=!tip;
 };
 if(teacher)credential.oninput=credential.onkeyup=hints;
 if(teacher&&local){
  api('/demo-accounts',undefined,{},true).then(names=>{
   if(!alive(key)||user||!Array.isArray(names)||!names.includes('teacher'))return;
   const row=$('#demoLogins');
   row.innerHTML='<small>本机演示 · 点击填入</small>'+btn('fill-teacher','教师账号','','soft');
   row.hidden=false;
   activate('fill-teacher',()=>{
    form.elements.username.value='teacher';credential.value='Teach@2026';
    $('.error',form).textContent='';hints();$('.primary',form).focus();
   },row);
  }).catch(()=>{});
 }
 submitForm(form,async v=>{
  let me;
  try{me=await api('/login',{username:v.username.trim(),credential:teacher?v.credential:v.credential.trim(),role:entry.role})}
  catch(e){
   if(e.status===401)throw new Error(teacher?'教师账号或密码不匹配，请重新输入。':'学号或姓名不匹配，请与班级名册核对。');
   throw e;
  }
  if(!alive(key))return;
  user=me;go('home');
 });
}
function shell(page){
 const entries=student()?
   [['home','统一考试','desk'],['history','我的成绩','chart']]:
   [['home','统一考试','desk'],['banks','题库管理','file'],['history','考试成绩','chart'],['room','机房连接','users'],['users','账号管理','user']];
 app.innerHTML=`<header><div class="top">${brand}
  <nav>${entries.map(([code,title,icon])=>`<a class="${page===code?'active':''}" href="#${code}">${I(icon)}${title}</a>`).join('')}</nav>
  <div class="account">
   <span class="network">服务已连接</span>
   <details><summary><span class="avatar">${h(Array.from(user.name||user.username)[0])}</span><span class="me">${h(user.name)}<small>${roles[user.role]}</small></span>${I('down',15)}</summary>
    <div class="dropdown">
     <b>${h(user.name)}</b><p>${h(user.clazz||roles[user.role])}　${h(user.username)}</p>
     ${!student()?link('/api/backup','下载数据备份','download','plain'):''}
     ${student()?'':btn('password','修改密码','lock','plain')}
     ${btn('logout','退出登录','exit','plain')}
    </div></details>
  </div></div></header>
 <main class="work" id="work"><div class="loading">正在读取数据…</div></main>`;
 activate('logout',()=>confirmBox('退出登录',`<p>${current?'退出后本场计时仍会继续。请先提交答卷，或在截止前重新登录。':'确认退出当前账号吗？'}</p>`,'退出登录',async()=>{
  await api('/logout',{});user=null;go('');
 }));
 activate('password',()=>{
  $('details').open=false;
  popup('修改密码',`<form>${input('oldPassword','当前密码','type="password" required autocomplete="current-password"')}${input('newPassword','新密码','type="password" required minlength="8" placeholder="至少 8 位" autocomplete="new-password"')}${foot('保存密码')}</form>`);
  submitForm($('form',dialog),async data=>{await api('/password',data);dialog.close();toast('密码已更新')});
 });
}
document.addEventListener('click',e=>{
 const dd=$('header details');if(dd&&!dd.contains(e.target))dd.open=false;
});

// 考核列表、发布与成绩统计
function stateOf(e){
 const a=e.myAttempt;
 if(a?.status==='SUBMITTED')return ['done','已提交','green'];
 if(a?.status==='OVERDUE'||a?.deadline<=now())return ['late','待同步','red'];
 if(a)return ['active','作答中','blue'];
 if(e.closed)return ['closed','已关闭','gray'];
 if(e.startAt>now())return ['soon','待开始','amber'];
 return ['open',student()?'待参加':'开放中','green'];
}
const transferMode=e=>e.mode==='DIRECT'?'点对点下发':'全班广播';
function examCard(e){
 const [state,label,color]=stateOf(e);
 const a=e.myAttempt;
 const submitted=state==='done';
 const primary=student()?
   submitted?link('#result/'+a.id,'查看成绩','chart'):a?.clientMode==='DESKTOP'?tag('请返回学生客户端','blue'):state==='closed'?'':link('#exam/'+e.id,a?'继续考试':'进入考场','right','primary'):
   link('#monitor/'+e.id,e.closed?'查看成绩':'考场监控',e.closed?'chart':'desk',e.closed?'':'soft');
 return `<article class="exam-row">
  <div class="emblem ${h(e.modules.length===1?e.modules[0]:'')}">${I(e.modules.length===1?moduleIcon[e.modules[0]]:'book',26)}</div>
  <div class="exam-text"><div class="row"><h3>${h(e.title)}</h3>${tag(label,color)}${tag(transferMode(e),e.mode==='DIRECT'?'purple':'gray')}</div>
   <div class="meta"><span>${I('users',16)}${h(e.clazz)}</span><span>${I('clock',16)}${e.minutes} 分钟</span><span>${I('medal',16)}${e.total} 分</span><span>${fmt(e.startAt)} 开放</span></div>
   ${tags(e.modules)}
  </div>
  <div class="exam-stats">${student()?submitted?`<strong>${num(a.score)}</strong> 分`:a?`<small>截止 ${fmt(a.deadline)}</small>`:'':`<div class="between"><small>已提交</small><span><b>${e.submitted}</b> / ${e.count}</span></div>${progress(e.submitted,e.count)}<small>${e.active} 人作答中</small>`}</div>
  <div class="row">${primary}${student()?'':link('#analysis/'+e.id,'学情分析','chart','plain')}</div>
 </article>`;
}
async function fetchExams(){
 const papers=await api('/exams');
 if(student()){
  const ids=papers.filter(e=>!e.closed&&!e.received).map(e=>e.id);
  for(let i=0;i<ids.length;i+=1000){
   api('/exams/received',{ids:ids.slice(i,i+1000)},{},true).catch(()=>{}); // Retry at next refresh.
  }
 }
 return papers;
}
async function dashboard(main,key,archive){
 let exams=await fetchExams();
 if(!alive(key))return;
 const title=student()?(archive?'我的成绩':'统一考试'):(archive?'考试成绩':'统一考试');
 main.innerHTML=heading(title,student()?`${user.clazz}　${user.name}　${user.username}`:archive?'包含进行中和已关闭的统一考试，可查看成绩与导出报表。':'向全班广播考试，或点对点下发给指定学生。在考场监控中查看接收与交卷进度。',
  btn('refresh','刷新','refresh')+(!archive&&!student()?btn('create','下发考试','plus','primary'):''))
 +'<div id="stats"></div>'
 +`<section class="panel">
   <div class="toolbar">
    <div id="filter" class="tabs"></div>
    <div class="row">${student()?'':'<select id="classFilter" aria-label="班级"></select>'}${search(student()?'搜索考核名称':'搜索考核或班级')}</div>
   </div><div id="list"></div>
 </section>`;
 let status='all',busy=false;
 function paint(){
  const done=exams.filter(e=>e.myAttempt?.status==='SUBMITTED');
  const states=student()?{all:'全部',open:'待参加',active:'作答中',soon:'待开始',late:'待同步',closed:'已关闭'}:{all:'全部',open:'开放中',soon:'待开始'};
  const collection=exams.filter(e=>student()?(e.myAttempt?.status==='SUBMITTED')===archive:archive||!e.closed);
  const clazz=$('#classFilter');
  if(clazz){
   const c=clazz.value,items=[...new Set(collection.map(e=>e.clazz))];
   const html=opt('','全部班级')+items.map(v=>opt(v,v,c)).join('');
   if(clazz.dataset.items!==JSON.stringify(items)){
    clazz.innerHTML=html;clazz.dataset.items=JSON.stringify(items);
   }
  }
  if(student()){
   $('#stats').innerHTML=metrics([
    ['file','待参加',exams.filter(e=>stateOf(e)[0]==='open').length,'blue','场'],
    ['clock','作答中',exams.filter(e=>e.myAttempt&&e.myAttempt.status!=='SUBMITTED').length,'amber','场'],
    ['check','已提交',done.length,'green','场'],
    ['medal','平均得分率',done.length?num(done.reduce((n,e)=>n+e.myAttempt.score/e.total*100,0)/done.length)+'%':'—','purple']
   ]);
  }else{
   const count=sum(collection,'submitted');
   $('#stats').innerHTML=metrics([
    ['book',archive?'全部考试':'开放中',archive?collection.length:collection.filter(e=>stateOf(e)[0]==='open').length,'blue','场'],
    ['users','应考人次',sum(collection,'count'),'purple'],
    ['clock','正在作答',sum(collection,'active'),'amber','人'],
    ['check','已提交',count,'green','份']
   ]);
  }
  let list=collection.filter(e=>!clazz?.value||e.clazz===clazz.value);
  if(archive)$('#filter').innerHTML=`<h2>${student()?'已提交的考试':'所有统一考试'}</h2>`;
  else{
   $('#filter').innerHTML=Object.entries(states).map(([id,name])=>`<button data-filter="${id}" aria-pressed="${status===id}">${name}<small>${id==='all'?list.length:list.filter(e=>stateOf(e)[0]===id).length}</small></button>`).join('');
   $$('[data-filter]').forEach(el=>el.onclick=()=>{status=el.dataset.filter;paint()});
  }
  const term=$('#search').value.trim().toLowerCase();
  list=list.filter(e=>(status==='all'||stateOf(e)[0]===status)&&(e.title+' '+e.clazz).toLowerCase().includes(term));
  $('#list').innerHTML=list.map(examCard).join('')||empty(!collection.length?'暂时没有考核记录':'没有匹配的考核',collection.length?'请调整筛选条件':archive?'交卷后可查看成绩。':student()?'教师下发考试后，这里会自动更新。':'点击“下发考试”选择班级和题库。');
 }
 async function refresh(silent=false){
  if(busy)return;busy=true;
  try{exams=await fetchExams();if(alive(key)){paint();if(!silent)toast('已更新考核列表')}}
  catch(e){if(!silent)toast(e.message)}finally{busy=false}
 }
 paint();
 $('#search').oninput=paint;
 if(!student())$('#classFilter').onchange=paint;
 activate('refresh',()=>refresh());
 activate('create',()=>createExam(key).catch(e=>toast(e.message)));
 liveRefresh=()=>refresh(true);
 ticker=setInterval(()=>refresh(true),7000);
}
async function createExam(key,bankId=null,contact=null){
 const [room,banks]=await Promise.all([api('/room'),api('/banks')]);
 if(!alive(key))return;
 const classes=[...new Set(room.students.map(u=>u.clazz))];
 if(!classes.length){toast('请先在账号管理中添加或导入学生');return}
 if(!banks.length){toast('请先在题库管理中导入或新建题库');return}
 if(bankId&&!banks.some(b=>b.id===bankId)){toast('该题库已删除，请刷新后重新选择');return}
 if(contact&&!room.students.some(u=>u.username===contact.username&&u.clazz===contact.clazz)){
  toast('学生名册已变更，请刷新后重试');return;
 }
 popup('下发考试',`<form id="publish">
  ${input('title','考试名称','required maxlength="100" placeholder="例如　WPS 综合技能随堂测验"')}
  <div class="grid2">
   <label>参考班级<select name="clazz" required>${classes.map(c=>opt(c,c,contact?.clazz)).join('')}</select></label>
   <label>考核题库<select name="bankId" required>${banks.map(b=>opt(b.id,b.name,bankId)).join('')}</select></label>
  </div>
  <fieldset class="delivery">
   <legend>下发方式</legend>
   <div class="grid2">
    <label><input type="radio" name="mode" value="BROADCAST" ${contact?'':'checked'}>广播传输 · 全班</label>
    <label><input type="radio" name="mode" value="DIRECT" ${contact?'checked':''}>点对点传输 · 指定学生</label>
   </div>
   <div id="selection" hidden>
    <input id="recipientSearch" type="search" aria-label="搜索接收学生" placeholder="查找姓名或学号，可勾选多人">
    <div id="recipients"></div><small id="noMatch" hidden>没有匹配的学生</small>
   </div>
   <div class="between"><b id="deliveryCount" aria-live="polite"></b>${btn('clear','清空选择','','plain')}</div>
  </fieldset>
  <div id="bankPreview"></div>
  <div class="grid2">${input('minutes','时长（分钟）','required type="number" min="1" max="360"',45)}
   ${input('total','满分（分）','required type="number" min="1" max="1000"',100)}</div>
  ${input('startAt','开放时间（不填则立即开放）','type="datetime-local"')}
  <label>考试须知<textarea name="notice" rows="2" maxlength="2000" placeholder="提醒考生注意素材、保存和交卷要求"></textarea></label>
  ${note('离线学生登录后可接收考试。每人限交一次，答卷点对点上传至教师机，阅卷后自动记录成绩。')}
  ${foot('确认下发')}
 </form>`,true);
 const form=$('#publish'),selection=$('#selection'),searchBox=$('#recipientSearch'),list=$('#recipients');
 const direct=()=>form.elements.mode.value==='DIRECT';
 const recipients=()=>direct()?$$('input:checked',list).map(el=>el.value):[];
 function counts(){
  selection.hidden=!direct();
  $('[data-op=clear]',form).hidden=!direct();
  const total=list.children.length;
  $('#deliveryCount').textContent=direct()?`已选 ${recipients().length} / ${total} 人`:`广播给全班 ${total} 人`;
 }
 function loadClass(){
  searchBox.value='';$('#noMatch').hidden=true;
  list.innerHTML=room.students.filter(u=>u.clazz===form.elements.clazz.value).map(u=>`
   <label><input type="checkbox" value="${h(u.username)}" ${u.username===contact?.username?'checked':''}>
    <span>${h(u.name)}　<small>${h(u.username)}</small></span>
    ${u.online?tag('在线','green'):tag('离线','gray')}</label>`).join('');
  counts();
 }
 searchBox.oninput=()=>{
  const q=searchBox.value.trim().toLowerCase();
  for(const row of list.children)row.hidden=!row.textContent.toLowerCase().includes(q);
  $('#noMatch').hidden=!!$('label:not([hidden])',list);
 };
 searchBox.onkeydown=event=>{if(event.key==='Enter')event.preventDefault()};
 activate('clear',()=>{$$('input:checked',list).forEach(x=>x.checked=false);counts()},form);
 $('.delivery',form).onchange=counts;
 form.elements.clazz.onchange=loadClass;loadClass();
 function selected(){
  const b=banks.find(b=>b.id===+form.elements.bankId.value);
  form.elements.total.min=b.rules.length;
  form.elements.total.value=Math.min(1000,sum(b.rules,'points'));
  $('#bankPreview').innerHTML=`<details class="fold"><summary>预览题目 · ${b.rules.length} 个评分点 ${I('down')}</summary>${ruleList(b.rules)}</details>`;
 }
 form.elements.bankId.onchange=selected;selected();
 if(bankId)form.elements.title.value=banks.find(b=>b.id===bankId).name;
 submitForm(form,async v=>{
  const targets=recipients();
  if(direct()&&(!targets.length||targets.length>1000))throw new Error('点对点传输请勾选 1 至 1000 名学生');
  const result=await api('/exams',{...v,recipients:targets,title:v.title.trim(),bankId:+v.bankId,minutes:+v.minutes,total:+v.total,startAt:v.startAt?new Date(v.startAt).getTime():0});
  if(!alive(key))return;
  dialog.close();toast(`考试已下发给 ${result.count} 人`);go('monitor/'+result.id);
 });
}
const statusNames={NONE:'待接收',READY:'已接收待开考',ACTIVE:'作答中',SUBMITTED:'已交卷',OVERDUE:'超时未交'};
const statusColors={NONE:'gray',READY:'purple',ACTIVE:'blue',SUBMITTED:'green',OVERDUE:'red'};
const stateRow=r=>r.attempt?.status||(r.user.seenAt?'READY':'NONE');
const submitted=r=>stateRow(r)==='SUBMITTED';
function reviewCharts(record){
 const {rows,errors,exam:e}=record,done=rows.filter(submitted);
 if(!done.length)return empty('暂无可分析的成绩','有学生交卷后将显示分数分布和高频扣分点。');
 const intervals=[['不及格',0,60],['60% — 69%',60,70],['70% — 79%',70,80],['80% — 89%',80,90],['优秀 ≥ 90%',90,101]];
 return `<div class="grid2 charts">
 <section class="panel pad"><h2>得分率分布</h2><p>按实际交卷人数统计</p>${intervals.map(([title,a,b])=>{
  const n=done.filter(r=>r.attempt.score/e.total*100>=a&&r.attempt.score/e.total*100<b).length;
  return `<div class="dist"><span>${title}</span>${progress(n,done.length,a===0?'red':a>=90?'green':'blue')}<b>${n} 人</b></div>`;
 }).join('')}</section>
 <section class="panel pad"><h2>高频扣分点</h2><p>按未得分人数排序</p><div class="errors">${[...errors].sort((a,b)=>b.count-a.count).map((x,i)=>`<div><small>${pad(i+1)}</small>${tag(modules[mod(x)]||'综合',mod(x))}<span>${h(x.label)}</span><b>${x.count} 人</b></div>`).join('')||'<p>所有考点均已掌握。</p>'}</div></section></div>`;
}
async function monitor(main,key,id,analysis){
 let record=await api(`/exams/${id}/monitor`),busy=false;
 if(!alive(key))return;
 const e=record.exam;
 main.innerHTML=`<a class="back" href="#${e.closed?'history':'home'}">${I('left')}返回考核列表</a>`+
 heading(e.title,`${transferMode(e)}　${e.clazz}　${e.minutes} 分钟　满分 ${e.total} 分　${fmt(e.startAt)} 开放`,
   btn('rules','题目详情','book')+(!e.closed?btn('close','关闭考核','','danger'):'' )+link(`/api/exams/${id}/export`,'导出 Excel','download','primary'))+
 `<div class="tabs subnav"><a class="${analysis?'':'active'}" href="#monitor/${id}">考场监控</a><a class="${analysis?'active':''}" href="#analysis/${id}">学情分析</a><small id="last" class="push"></small></div>
  <div id="overview"></div>
  <section class="panel"><div class="toolbar">
   <h2>${analysis?'成绩排名':'考生列表'}</h2><div class="row">
    <select id="stateFilter" aria-label="状态">${opt('','全部状态')+opts(statusNames)}</select>${search('搜索姓名或学号')}
   </div>
  </div><div id="roster"></div></section>`;
 activate('rules',async()=>{
  try{const detail=await api('/exams/'+id);if(alive(key))popup('题目详情',`<p>${h(detail.bankName)} · ${detail.rules.length} 个评分点</p><p class="pre">${h(e.notice)}</p>${ruleList(detail.rules)}`,true)}
  catch(err){toast(err.message)}
 });
 activate('close',()=>confirmBox('确认关闭考核',`<p>关闭「${h(e.title)}」后，将禁止新开考，已开始的学生仍可按时提交。该操作无法撤销。</p>`,'确认关闭',async()=>{
  await api(`/exams/${id}/close`,{});toast('考核已关闭');navigate();
 }));
 function roster(){
  const term=$('#search').value.trim().toLowerCase(),status=$('#stateFilter').value;
  const rows=record.rows.filter(r=>!status||stateRow(r)===status).filter(r=>(r.user.name+r.user.username).toLowerCase().includes(term));
  if(analysis)rows.sort((a,b)=>(a.rank||Infinity)-(b.rank||Infinity));
  const cols=analysis?['排名','考生','总分',...e.modules.map(m=>modules[m]),'状态','操作']:['考生','状态','考试接收时间','开考时间','截止时间','答卷接收时间','成绩','操作'];
  $('#roster').innerHTML=table(cols,rows.map(r=>{
   const a=r.attempt,state=stateRow(r);
   const who=`<td><b>${h(r.user.name)}</b><small>${h(r.user.username)}</small>${analysis?'':r.user.online?tag('在线','green'):tag('离线','gray')}</td>`;
   const status=tag(statusNames[state],statusColors[state])+(r.late?tag('延迟同步','amber'):a?.auto?tag('自动提交','amber'):'');
   const score=submitted(r)?`<strong class="${a.score/e.total<.6?'bad':'good'}">${num(a.score)}</strong>`:'—';
   return `<tr>${analysis?`<td>${r.rank??'—'}</td>${who}<td>${score}</td>${e.modules.map(m=>`<td>${submitted(r)?num(r.parts[m]):'—'}</td>`).join('')}<td>${status}</td>`:`${who}<td>${status}</td><td>${fmt(r.user.seenAt||a?.startedAt)}</td><td>${fmt(a?.startedAt)}</td><td>${fmt(a?.deadline)}</td><td>${fmt(a?.submittedAt)}</td><td>${score}</td>`}
    <td>${submitted(r)?`<a href="#result/${a.id}/${analysis?'analysis':'monitor'}">查看明细</a>`:'—'}</td></tr>`;
  }),'没有符合条件的考生');
 }
 function paint(){
  $('#last').textContent=`${fmt(Date.now(),true).slice(11)} 更新 · 每 4 秒刷新`;
  if(record.exam.closed)$('[data-op="close"]')?.remove();
  const counts=state=>record.rows.filter(r=>stateRow(r)===state).length;
  const n=counts('SUBMITTED'),d=record.rows.length,received=d-counts('NONE');
  const meter=(label,count,cls)=>`<div class="progress-panel"><b>${label}</b>${progress(count,d,cls)}<span>${count} / ${d} 人</span><strong>${d?Math.round(count/d*100):0}%</strong></div>`;
  $('#overview').innerHTML=analysis?metrics([
   ['check','已阅卷',n,'blue','份'],['medal','平均分',n?num(record.average):'—','purple'],
   ['chart','及格率',n?num(record.passRate)+'%':'—','green'],['flag','优秀率',n?num(record.excellentRate)+'%':'—','amber']
  ])+reviewCharts(record):metrics([
   ['users','未开考',counts('NONE')+counts('READY'),'purple','人'],['clock','正在作答',counts('ACTIVE'),'blue','人'],
   ['check','已提交并阅卷',n,'green','人'],['info','超时未交',counts('OVERDUE'),'red','人']
  ])+`<section class="panel transfers">
   <div class="grid2">${meter('考试已接收',received,'blue')}${meter('成绩已入库',n,'green')}</div>
   <p>学生端确认收到考试通知后显示为已接收。答卷点对点上传至教师机，阅卷后记录成绩。</p>
  </section>`;
  roster();
 }
 $('#search').oninput=roster;$('#stateFilter').onchange=roster;
 paint();
 const reloadMonitor=async()=>{
  if(busy||document.hidden||!alive(key))return;busy=true;
  try{
   const latest=await api(`/exams/${id}/monitor`);
   if(alive(key)){
    // Ignore the server clock so polling does not reset horizontal scroll and filters.
    const changed=latest.exam.closed!==record.exam.closed || JSON.stringify(latest.rows)!==JSON.stringify(record.rows);
    record=latest;
    if(changed||!$('#last').textContent.includes('更新'))paint();
    else $('#last').textContent=`${fmt(Date.now(),true).slice(11)} 更新 · 每 4 秒刷新`;
   }
  }catch{if(alive(key))$('#last').textContent='连接中断，正在重试'}finally{busy=false}
 };
 liveRefresh=reloadMonitor;ticker=setInterval(reloadMonitor,4000);
}

// 学生作答、缓存同步和明细
const choiceRule=r=>r.type.startsWith('CHOICE_');
const hasFiles=e=>e.modules.some(m=>m!=='CHOICE');
const letter=i=>String.fromCharCode(65+i);
const showOptions=r=>`<div class="option-preview">${r.param.split(/\r?\n/).map((x,i)=>`<div>${letter(i)}. ${h(x)}</div>`).join('')}</div>`;
function ruleList(rules,attempt=null){
 const groups=[...new Set(rules.map(mod))];
 return groups.map(m=>{
  const list=rules.map((r,index)=>({r,index})).filter(it=>mod(it.r)===m);
  return `<section class="rule-section"><div class="row"><span class="symbol ${m}">${I(moduleIcon[m])}</span><h3>${modules[m]}</h3><small class="push">${list.length} 项 · ${sum(list.map(it=>it.r),'points')} 分</small></div>
  ${list.map(({r,index},i)=>{
   let extra='';
   if(choiceRule(r)){
    const multi=r.type==='CHOICE_MULTI';
    extra=attempt?`<div class="options" data-question="${index}">${r.param.split(/\r?\n/).map((x,k)=>
     `<label><input type="${multi?'checkbox':'radio'}" name="q${index}" value="${letter(k)}" ${(attempt.answers[index]||'').includes(letter(k))?'checked':''} ${attempt.queued?'disabled':''}><strong>${letter(k)}.</strong> ${h(x)}</label>`
    ).join('')}</div>`:showOptions(r)+(r.expected?`<small>答案 ${h(r.expected)}　${h(r.explanation)}</small>`:'');
   }else if(!attempt&&!student())extra=`<small>${h(r.type)}　${h(r.param)}　${h(r.expected)}</small>`;
   return `<div class="taskline"><span>${pad(i+1)}</span><div>${h(r.label)}<small>${h(r.path)}</small>${extra}</div><b>${r.points} 分</b></div>`;
  }).join('')}</section>`;
 }).join('');
}
let current=null, dbPromise;
function storage(method,arg){
 if(!dbPromise)dbPromise=new Promise((resolve,reject)=>{
  const req=indexedDB.open('campus-wps-exam',1);
  req.onupgradeneeded=()=>req.result.createObjectStore('attempts',{keyPath:'id'});
  req.onsuccess=()=>resolve(req.result);req.onerror=()=>reject(req.error);
 });
 return dbPromise.then(db=>new Promise((resolve,reject)=>{
  const tx=db.transaction('attempts',method.startsWith('get')?'readonly':'readwrite');
  const store=tx.objectStore('attempts'),req=arg===undefined?store[method]():store[method](arg);
  tx.oncomplete=()=>resolve(req.result);tx.onabort=()=>reject(tx.error);
 }));
}
function logEntry(a,msg){
 a.logs=(a.logs+`${fmt(Date.now()+a.offset,true)}　${msg}\n`).slice(-30000);
}
async function keepLocal(a){
 try{await storage('put',a);return true}
 catch{if(a===current)$('#storage').textContent='浏览器暂时无法缓存，请保管好本机作答文件并在线交卷。';return false}
}
const syncing=new Set();
async function sendAnswer(a){
 if(syncing.has(a.id))return;
 syncing.add(a.id);
 try{
  const data=new FormData();
  if(a.file)data.append('file',a.file,a.fileName||a.file.name||'work.zip');
  data.append('answers',JSON.stringify(a.answers||{}));data.append('logs',a.logs);data.append('auto',String(a.auto));
  const response=await api(`/attempts/${a.id}/submit`,data,{'X-Submit-Token':a.token},true);
  if(response?.attempt?.id!==a.id||response.attempt.status!=='SUBMITTED'||
    !Number.isInteger(response.attempt.score)||!response.user?.username)
   throw new Error('尚未收到有效交卷回执。');
  await storage('delete',a.id).catch(()=>{});
  if(current===a){
   current=null;dialog.close();
   if(user?.username===response.user.username){
    go('result/'+a.id);toast('教师机已收到答卷，成绩已记录');
   }else navigate();
  }else if(user?.username===response.user.username)toast('教师机已收到待交答卷，成绩已记录');
 }catch(e){
  if(current===a){
   $('#syncNote').textContent=`${e.message} 页面将自动重试。`;
   $('#send').disabled=false;$('#send').textContent='重新同步';
  }
 }finally{syncing.delete(a.id)}
}
async function flushQueue(){
 if(current?.queued)await sendAnswer(current);
 const records=await storage('getAll').catch(()=>[]);
 for(const a of records){
  if(a.id===current?.id)continue;
  if(!a.queued&&Date.now()+a.offset>=a.deadline){
   a.queued=true;a.auto=true;logEntry(a,'已截止，自动提交上次选中的答卷');await keepLocal(a);
  }
  if(a.queued)await sendAnswer(a);
 }
}
window.addEventListener('online',()=>{if(entry?.role==='STUDENT')flushQueue()});
window.addEventListener('offline',()=>network(false));
document.addEventListener('visibilitychange',()=>{
 if(current&&!current.queued){
  logEntry(current,document.hidden?'考试页面转至后台':'返回考试页面');
  keepLocal(current);
 }
});
window.addEventListener('beforeunload',e=>{
 if(current){e.preventDefault();e.returnValue=''}
});
async function examPage(main,key,id){
 const exam=await api('/exams/'+id);
 if(!alive(key))return;
 if(exam.myAttempt?.status==='SUBMITTED'){go('result/'+exam.myAttempt.id);return}
 async function begin(){
  const {attempt:a,token,exam:paper}=await api(`/exams/${id}/start`,{});
  if(!alive(key))return;
  if(a.status==='SUBMITTED'){go('result/'+a.id);return}
  const local=await storage('get',a.id).catch(()=>null);
  if(!alive(key))return;
  current=local?.token===token?local:{id:a.id,token,deadline:a.deadline,offset:clockOffset,logs:'',file:null,queued:false,auto:false};
  current.offset=clockOffset;
  if(!current.queued)logEntry(current,local?'继续作答':'进入网页考场');
  answerPage(main,paper,current);
 }
 if(exam.myAttempt){await begin();return}
 const fileTask=hasFiles(exam);
 main.innerHTML=`<a class="back" href="#home">${I('left')}统一考试</a>
 <section class="panel pad intro-exam"><div class="row">${tags(exam.modules)}</div>
 <h1>${h(exam.title)}</h1><p>${h(exam.clazz)}　${exam.minutes} 分钟　满分 ${exam.total} 分</p>
 <hr><h2>作答须知</h2><p class="pre">${h(exam.notice||'请独立完成全部题目。')}</p>
 <ol><li>开始后单独计时，离开页面不暂停。本场考试每人提交一次。</li>
 ${exam.modules.includes('CHOICE')?'<li>直接在页面上作答。单选题选一项，多选题需全部选对才得分。</li>':''}
 ${fileTask?'<li>下载并解压素材，在 WPS 中完成操作，将答题目录中的所有内容压缩为 ZIP 后选择上传。</li>':''}
 <li>请保持此页打开。到时自动提交已选择的答案${fileTask?'和最后一次选择的 ZIP':''}。</li></ol>
 <div class="actions">${fileTask?link(`/api/exams/${id}/materials`,'下载素材','download','','id="materials"'):''}<button class="btn primary" id="start"></button></div>
 </section>`;
 const b=$('#start');
 const tick=()=>{
  const delay=exam.startAt-now();
  b.disabled=exam.closed||delay>0;
  if(fileTask)$('#materials').hidden=b.disabled;
  b.textContent=exam.closed?'已关闭':delay>0?'距离开考 '+timeLeft(delay):'开始考试';
 };tick();ticker=setInterval(tick,1000);
 b.onclick=()=>confirmBox('确认开始作答',`<p>本次共 ${exam.minutes} 分钟，开始后将持续计时。</p>`,'确认开始',async()=>{await begin()});
}
// The main page owns the timer and submission. The compact view only shows the task instructions.
let taskWindow=null;
function closeTasks(){
 const panel=taskWindow;
 taskWindow=null;
 if(!panel)return;
 panel.stop?.();
 if(panel.child&&!panel.child.closed)panel.child.close();
 panel.root.remove();
}
function compactSteps(rules){
 return rules.map((rule,index)=>({rule,index})).filter(step=>!choiceRule(step.rule));
}
function compactMarkup(steps,pinned,inline){
 return `<div class="mini-bar"><strong>操作要求</strong><b data-remaining></b>
  <button type="button" data-return>返回答题</button></div>
  <div class="mini-tools">
   <select data-index aria-label="选择题目">${steps.map(({rule},i)=>opt(i,(i+1)+' · '+modules[mod(rule)]+' · '+rule.path)).join('')}</select>
   <select data-scale aria-label="题目字号" title="调整题目字号">${[75,85,100,115,130,150].map(v=>opt(v,v+'%',100)).join('')}</select>
  </div>
  <article class="mini-copy" tabindex="0"><small data-file></small><p data-text></p></article>
  <div class="mini-nav"><button type="button" class="btn soft" data-prev>上一题</button>
   <span data-position></span><button type="button" class="btn primary" data-next>下一题</button></div>
  <small class="mini-note">${inline?'已在页内缩小。允许弹窗后可单独打开。':pinned?'已置顶，可拖动或拉伸窗口。请保持原答题页打开。':'普通小窗，可与 WPS 并排使用。请保持原答题页打开。'}</small>`;
}
async function openTasks(e,a,onExpire){
 const steps=compactSteps(e.rules);
 if(!steps.length||current!==a||a.queued)return;
 if(taskWindow){taskWindow.child?.focus();return}
 let child=null,pinned=false;
 if(window.documentPictureInPicture?.requestWindow){
  try{
   child=await window.documentPictureInPicture.requestWindow({width:375,height:375});
   pinned=true;
  }catch{/* Restricted contexts can still use the standard popup or the inline view. */}
 }
 if(!child){
  try{child=window.open('','_blank','popup=yes,width=380,height=405,resizable=yes,scrollbars=yes')}catch{}
 }
 if(a!==current||a.queued||taskWindow){child?.close();return}
 const doc=child?.document||document;
 if(child){
  doc.title='WPS 操作要求';
  const style=doc.createElement('link');
  style.rel='stylesheet';style.href=new URL('/app.css',location.href).href;
  doc.head.appendChild(style);
  doc.documentElement.lang='zh-CN';
 }
 const root=doc.createElement('section');
 root.className='mini-task'+(child?'':' mini-inline');
 root.setAttribute('aria-label','WPS 操作要求');
 root.innerHTML=compactMarkup(steps,pinned,!child);
 doc.body.appendChild(root);
 const panel=taskWindow={child,root};
 const get=field=>$('[data-'+field+']',root);
 const scale=get('scale'),index=get('index');
 const draw=i=>{
  a.taskIndex=Math.max(0,Math.min(steps.length-1,i));
  const {rule}=steps[a.taskIndex];
  index.value=String(a.taskIndex);
  get('position').textContent=(a.taskIndex+1)+' / '+steps.length;
  get('file').textContent=rule.path+'　·　'+rule.points+' 分';
  get('text').textContent=rule.label;
  $('.mini-copy',root).scrollTop=0;
  get('prev').disabled=!a.taskIndex;
  get('next').disabled=a.taskIndex===steps.length-1;
 };
 const zoom=()=>{
  a.taskScale=Number(scale.value)||100;
  $('.mini-copy',root).style.fontSize=16*a.taskScale/100+'px';
 };
 scale.value=String(a.taskScale||100);
 zoom();draw(a.taskIndex||0);
 get('prev').onclick=()=>draw(a.taskIndex-1);
 get('next').onclick=()=>draw(a.taskIndex+1);
 index.onchange=()=>draw(Number(index.value));
 scale.onchange=zoom;
 get('return').onclick=()=>{closeTasks();window.focus();$('#miniOpen')?.focus()};
 const refresh=()=>{
  if(taskWindow!==panel)return;
  if(current!==a||a.queued||child?.closed){closeTasks();return}
  const remaining=a.deadline-now();
  get('remaining').textContent=timeLeft(remaining);
  get('remaining').classList.toggle('bad',remaining<300000);
  if(remaining<=0)onExpire();
 };
 child?.addEventListener('pagehide',()=>{if(taskWindow===panel){panel.child=null;closeTasks()}},{once:true});
 const clock=child||window,id=clock.setInterval(refresh,500);
 panel.stop=()=>{if(!clock.closed)clock.clearInterval(id)};
 refresh();
}
window.addEventListener('pagehide',closeTasks);
function answerPage(main,e,a){
 clearInterval(ticker);
 a.answers??={};
 const fileTask=hasFiles(e), questions=e.rules.filter(choiceRule).length;
 main.innerHTML=`<div class="answer-grid">
 <section class="panel pad"><h1>${h(e.title)}</h1><p>${h(e.clazz)}　${e.minutes} 分钟　满分 ${e.total} 分</p>
 ${e.notice?`<p class="pre">${h(e.notice)}</p>`:''}
 ${ruleList(e.rules,a)}</section>
 <aside class="panel pad sticky">
  <p>剩余作答时间</p><div class="timer" id="clock"></div><small>截止 ${fmt(a.deadline,true)}</small>
  ${fileTask?'<button type="button" class="btn soft full" id="miniOpen">缩小题目 · 小窗看要求</button>':''}
  <div id="choiceProgress"></div>
  <div ${fileTask?'':'hidden'}><hr>${link(`/api/exams/${e.id}/materials`,'下载考试素材','download','soft full')}
  <p class="instruct">解压素材，完成操作后将全部作答文件压缩为 ZIP。</p>
  <label class="drop" id="drop">${I('upload',26)}<strong id="filename"></strong><small>点击选择或拖入 ZIP · 最大 20 MB</small><input type="file" id="answer" accept=".zip" class="visually-hidden"></label></div>
  <small id="storage"></small><div class="error" id="syncNote" role="status"></div>
  <button class="btn primary full" id="send">提交答卷</button>
  <p class="instruct">请保持本页打开，到时自动提交。${fileTask?'文件修改后请重新打包并选择。':''}</p>
 </aside></div>`;
 const fileEl=$('#answer'),button=$('#send'),drop=$('#drop');
 if(fileTask)$('#miniOpen').onclick=async event=>{
  const opener=event.currentTarget;opener.disabled=true;
  try{await openTasks(e,a,()=>submit(true))}catch{closeTasks();toast('无法打开小窗，请允许此站点弹出窗口后再试。')}
  finally{opener.disabled=a.queued}
 };
 const answered=()=>Object.values(a.answers).filter(Boolean).length;
 const updateProgress=()=>{if(questions)$('#choiceProgress').innerHTML=`<hr>已答 ${answered()} / ${questions} 道选择题${progress(answered(),questions,'blue')}`};
 updateProgress();
 $$('.options',main).forEach(group=>group.onchange=async()=>{
  if(a.queued||current!==a||now()>=a.deadline){if(!a.queued)submit(true);return}
  a.answers[group.dataset.question]=$$('input:checked',group).map(x=>x.value).join('');
  updateProgress();
  if(await keepLocal(a)&&current===a&&!a.queued)$('#storage').textContent='已保存当前选择';
 });
 const display=()=>{
  const fname=a.fileName||a.file?.name;
  $('#filename').textContent=a.file?`${fname} · ${Math.ceil(a.file.size/1024)} KB`:'选择答卷';
  drop.classList.toggle('loaded',!!a.file);
 };
 function lockAnswer(){
  closeTasks();
  if(fileTask)$('#miniOpen').disabled=true;
  $$('.options input',main).forEach(x=>x.disabled=true);fileEl.disabled=true;button.disabled=true;button.textContent='正在上传答卷…';
  $('#clock').textContent='等待教师机确认';
 }
 async function submit(auto){
  if(current!==a||syncing.has(a.id))return;
  if(!a.queued){
   a.queued=true;a.auto=auto;
   logEntry(a,(auto?'到时自动提交':'手动提交')+
    (questions?` 选择题已答 ${answered()} / ${questions} 道`:'')+
    (fileTask?(a.file?' '+(a.fileName||a.file.name):' 未附操作答卷'):''));
  }
  dialog.close();lockAnswer();
  const cached=await keepLocal(a);
  if(current===a){
   if(cached)$('#storage').textContent='已在本机保存，请保持页面打开，等待教师机确认。';
   await sendAnswer(a);
  }
 }
 async function choose(file){
  if(!file||a.queued)return;
  if(now()>=a.deadline){submit(true);return}
  if(!/\.zip$/i.test(file.name)||file.size>20*1024*1024||!file.size){toast('请选择不超过 20 MB 的非空 ZIP 文件');return}
  let snapshot;
  try{snapshot=new Blob([await file.arrayBuffer()],{type:file.type||'application/zip'})}
  catch{toast('无法读取所选文件，请关闭占用程序后重新选择');return}
  if(a.queued||current!==a)return;
  a.file=snapshot;a.fileName=file.name;logEntry(a,'选择答卷 '+file.name);display();
  if(await keepLocal(a)&&a===current&&!a.queued)$('#storage').textContent='答卷已缓存在此浏览器，尚未交卷。';
 }
 fileEl.onchange=()=>{choose(fileEl.files[0]);fileEl.value=''};
 drop.ondragover=ev=>ev.preventDefault();drop.ondrop=ev=>{ev.preventDefault();choose(ev.dataTransfer.files[0])};
 button.onclick=()=>{
  if(a.queued)return submit(a.auto);
  const summary=(questions?`<p>选择题已答 ${answered()} / ${questions} 道，未作答的题目不得分。</p>`:'')+
    (fileTask?(a.file?`<p>操作答卷　${h(a.fileName||a.file.name)}</p>`:note('尚未选择 ZIP，操作题将得 0 分。','warn')):'');
  confirmBox('确认交卷',summary+'<p>答卷将点对点上传至教师机。提交后不可修改，请等待成绩回执。</p>','确认交卷',()=>submit(false));
 };
 display();
 const tick=()=>{
  if(a.queued||current!==a)return;
  const remain=a.deadline-now();$('#clock').textContent=timeLeft(remain);$('#clock').classList.toggle('bad',remain<300000);
  if(remain<=0)submit(true);
 };
 if(a.queued)submit(a.auto);else{keepLocal(a);tick()}
 ticker=setInterval(tick,500);
}
async function resultPage(main,key,id,from){
 const r=await api('/attempts/'+id);
 if(!alive(key))return;
 const {exam:e,attempt:a,items,user:u}=r;
 const pass=a.score>=.6*e.total;
 const misses=items.filter(i=>i.earned<i.rule.points);
 main.innerHTML=`<a class="back" href="#${student()?'history':(from==='analysis'?'analysis':'monitor')+'/'+e.id}">${I('left')}返回${student()?'我的成绩':from==='analysis'?'学情分析':'考场监控'}</a>
 ${heading(e.title,`${u.name}　${u.username}　${u.clazz}`,btn('print','打印成绩单','file')+(!student()&&hasFiles(e)?btn('file','下载答卷','download','primary'):''))}
 ${student()?`<div class="receipt">${I('check')}教师机已收到答卷，成绩已记录。<small>交卷回执 #${a.id}　${fmt(a.submittedAt,true)}</small></div>`:''}
 <section class="panel pad result">
  <div><p>考核成绩 ${tag(pass?'及格':'未及格',pass?'green':'red')}</p><strong>${num(a.score)}</strong> / ${e.total} 分</div>
  <div class="breakdown">${e.modules.map(m=>{
   const part=items.filter(i=>mod(i.rule)===m),score=sum(part,'earned'),max=sum(part.map(i=>i.rule),'points');
   return `<div class="dist"><span>${modules[m]}</span>${progress(score,max,m)}<b>${score} / ${max}</b></div>`;
  }).join('')}</div>
  <div class="times">开始　${fmt(a.startedAt,true)}<br>提交　${fmt(a.submittedAt,true)}<br>${tag(a.auto?'自动交卷':'手动交卷','blue')}${r.late?' '+tag('延迟同步','amber'):''}</div>
 </section>
 <section class="panel"><div class="toolbar"><div class="tabs"><button id="all" aria-pressed="true">全部考点 <small>${items.length}</small></button><button id="miss" aria-pressed="false">扣分项 <small>${misses.length}</small></button></div><select id="module" aria-label="模块">${opt('','全部题型')}${e.modules.map(m=>opt(m,modules[m])).join('')}</select></div>
 <div id="points"></div></section>${student()?'':`<details class="fold panel"><summary>作答日志 ${I('down')}</summary><pre>${h(r.logs||'无记录')}</pre></details>`}`;
 let errorsOnly=false;
 function fill(){
  const m=$('#module').value;
  $('#all').setAttribute('aria-pressed',String(!errorsOnly));$('#miss').setAttribute('aria-pressed',String(errorsOnly));
  $('#points').innerHTML=table(['题型','题目要求与保存路径','实得 / 应得','判定说明'],(errorsOnly?misses:items).filter(i=>!m||mod(i.rule)===m).map(({rule,earned,reason})=>`<tr><td>${tag(modules[mod(rule)],mod(rule))}</td><td class="wrap">${h(rule.label)}<small>${h(rule.path)}</small>${choiceRule(rule)?showOptions(rule):''}</td><td>${earned} / ${rule.points}</td><td class="wrap ${earned===rule.points?'good':'bad'}">${h(reason)}</td></tr>`),'没有对应的扣分项');
 }
 $('#all').onclick=()=>{errorsOnly=false;fill()};$('#miss').onclick=()=>{errorsOnly=true;fill()};$('#module').onchange=fill;fill();
 activate('print',()=>window.print());
 activate('file',async()=>{
  try{
   const resp=await fetch(`/api/attempts/${id}/file`);
   if(!resp.ok){toast('该场考试无可下载的答卷，或当前账号无权访问。');return}
   download(await resp.blob(),`${u.username}-${u.name}-答卷.zip`);
  }catch{toast('下载失败，请检查网络')}
 });
}

// 教师工具与页面入口
function download(blob,filename){
 const url=URL.createObjectURL(blob);const a=document.createElement('a');
 a.href=url;a.download=filename;a.click();setTimeout(()=>URL.revokeObjectURL(url),10000);
}
async function usersPage(main,key){
 const users=await api('/users');
 if(!alive(key))return;
 main.innerHTML=heading('账号管理',`共 ${users.length} 个账号，含 ${users.filter(u=>u.role==='STUDENT').length} 名学生。`,
 link('/api/backup','数据备份','download')+btn('import','导入学生','upload')+btn('add','新增账号','plus','primary'))+
 `<section class="panel"><div class="toolbar"><h2>账号名册</h2><div class="row"><select id="role" aria-label="角色">${opt('','全部角色')+opts(roles)}</select>${search('账号、姓名或班级')}</div></div><div id="people"></div></section>`;
 function fill(){
  const role=$('#role').value,term=$('#search').value.trim().toLowerCase();
  $('#people').innerHTML=table(['姓名','学号 / 账号','班级','角色'],users.filter(u=>(!role||u.role===role)&&(u.name+u.username+(u.clazz||'')).toLowerCase().includes(term)).map(u=>`<tr><td><b>${h(u.name)}</b></td><td>${h(u.username)}</td><td>${h(u.clazz||'—')}</td><td>${tag(roles[u.role],u.role==='TEACHER'?'blue':'gray')}</td></tr>`),'没有符合条件的账号');
 }
 $('#search').oninput=fill;$('#role').onchange=fill;fill();
 activate('add',()=>{
  popup('新增账号',`<form><label>账号角色<select name="role">${opts(roles)}</select></label>${input('name','姓名','required maxlength="100"')}${input('username','学号 / 账号','required maxlength="50" pattern="[^\\s]+" autocomplete="off"')}<div id="extra"></div>${foot('创建账号')}</form>`);
  const form=$('form',dialog);
  const change=()=>$('#extra').innerHTML=form.elements.role.value==='STUDENT'?input('clazz','班级','required maxlength="100"'):input('password','初始密码','type="password" minlength="8" maxlength="72" required autocomplete="new-password"');
  form.elements.role.onchange=change;change();
  submitForm(form,async v=>{await api('/users',v);toast('账号已创建');navigate()});
 });
 activate('import',()=>{
  popup('批量导入学生',`<form><p>上传 XLSX 或 UTF-8 CSV 文件，按学号、姓名、班级三列排列，首行可包含表头。每次最多导入 1000 条。</p>
   ${btn('sample','下载 CSV 模板','download','soft')}
   <label>选择名单<input type="file" accept=".xlsx,.csv" name="file" required></label>${foot('开始导入')}</form>`);
  activate('sample',()=>download(new Blob(['\uFEFF学号,姓名,班级\r\n'],{type:'text/csv;charset=utf-8'}),'学生名单模板.csv'),dialog);
  submitForm($('form',dialog),async(v,f)=>{const res=await api('/users/import',new FormData(f));toast(`成功导入 ${res.count} 条记录`);navigate()});
 });
}
function importDialog(key){
 popup('导入题库',`<form id="bankImport">
 <p>可导入 Excel 选择题模板、第一版教师端生成的 .wpexam、题库 ZIP 或 JSON 清单。</p>
 <label>题库文件<input name="file" type="file" required accept=".xlsx,.json,.zip,.wpexam"></label>
 <p>软件安装包和学生答卷不能直接作为题库。旧版文件请先核对转换出的考点，再保存。</p>
 ${foot('预览题库')}</form>`);
 submitForm($('#bankImport'),async(v,f)=>{
  const content=new FormData(f);
  const {bank,note:hint}=await api('/banks/import',content);
  if(!alive(key))return;
  popup('确认导入',`<form id="confirmBank">
   ${input('name','题库名称','required maxlength="100"',bank.name)}
   <p>${bank.rules.length} 个评分点　共 ${sum(bank.rules,'points')} 分</p>
   ${hint?note(h(hint),'warn'):''}
   ${ruleList(bank.rules)}${foot('确认导入')}</form>`,true);
  submitForm($('#confirmBank'),async edited=>{
   content.set('name',edited.name);content.set('save','true');
   await api('/banks/import',content);dialog.close();toast('题库已导入，可下发考试');navigate();
  });
 });
}
function params(r){
 const kind=r.type||'FILE_DIR';
 if(kind.startsWith('CHOICE_')){
  const multi=kind==='CHOICE_MULTI';
  return `<input type="hidden" name="path" value="${multi?'多选题':'单选题'}">
  <label>选项（每行一个，依次为 A 至 H）<textarea required name="param" rows="4" placeholder="选项 A&#10;选项 B&#10;选项 C&#10;选项 D">${h(r.param)}</textarea></label>
  ${input('expected','正确答案',multi?'required placeholder="例如 AC"':'required placeholder="例如 B"',r.expected)}
  ${input('explanation','答案解析（选填）','maxlength="1000"',r.explanation)}`;
 }
 return `${input('path','目标路径（相对答卷根目录）','required placeholder="如 通知.docx"',r.path)}
   <div class="grid2">${input('param','参数','',r.param)}${input('expected','期望值','',r.expected)}</div>`;
}
function teacherTrial(bank){
 const files=bank.rules.some(r=>!choiceRule(r));
 popup('教师试评分 · '+bank.name,`<form id="trial">
  <p>使用正式评分规则试做，结果只在这里显示，不产生考生记录。</p>
  ${files?link(`/api/banks/${bank.id}/materials`,'下载操作素材','download','soft'):''}
  ${ruleList(bank.rules,{answers:{}})}
  ${files?'<label>操作答卷 ZIP<input type="file" name="file" accept=".zip"></label>':''}
  ${foot('查看试评分')}</form>`,true);
 submitForm($('#trial'),async(v,f)=>{
  const body=new FormData(),answers={};
  $$('.options',f).forEach(group=>answers[group.dataset.question]=$$('input:checked',group).map(x=>x.value).join(''));
  if(v.file?.size)body.append('file',v.file);
  body.append('answers',JSON.stringify(answers));
  const items=await api('/banks/'+bank.id+'/trial',body);
  popup('教师试评分 · '+sum(items,'earned')+' / '+sum(bank.rules,'points')+' 分',
   table(['题目','得分','判定说明'],items.map(x=>`<tr><td class="wrap">${h(x.rule.label)}</td><td>${x.earned}/${x.rule.points}</td><td class="wrap">${h(x.reason)}</td></tr>`))+
    `<div class="actions">${btn('again','重新试评分','refresh','soft')}${btn('finish','完成','check','primary')}</div>`,true);
  activate('again',()=>teacherTrial(bank),dialog);activate('finish',()=>dialog.close(),dialog);
 });
}
async function banksPage(main,key){
 const [banks,types]=await Promise.all([api('/banks'),api('/types')]);
 if(!alive(key))return;
 main.innerHTML=heading('题库管理','支持单选、多选、操作题与混合组卷。已发布的试卷保留原评分规则。',link('/api/banks/template','选择题模板','download')+btn('importBank','导入题库','upload','soft')+btn('add','新建题库','plus','primary'))+
 `<div class="banks">${banks.map(b=>`<article class="panel pad">
  <span class="symbol blue">${I('book',23)}</span><h2>${h(b.name)}</h2><p>${b.rules.length} 个考点　${sum(b.rules,'points')} 分　${b.rules.every(choiceRule)?'在线选择题':b.hasMaterials?'独立素材':'默认素材'}</p>
  ${tags([...new Set(b.rules.map(mod))])}
  <div class="row bank-actions"><button class="btn" data-view="${b.id}">预览</button>${btn('trial'+b.id,'试评分')}<button class="btn soft" data-clone="${b.id}">复制并编辑</button><a class="btn" href="/api/banks/${b.id}/export">导出</a></div>
  <div class="row bank-publish">${btn('delete'+b.id,'删除题库','','danger')}${btn('formal'+b.id,'下发考试','desk','primary')}</div>
 </article>`).join('')}</div>`+(!banks.length?empty('暂无题库','请导入或新建题库。'):'');
 for(const b of banks){
  activate('trial'+b.id,()=>teacherTrial(b));
  activate('delete'+b.id,()=>confirmBox('删除题库',
   `<p class="pre">确认删除「${h(b.name)}」吗？删除后无法用它下发新考试。已下发的考试、素材和成绩会保留。</p>`,
   '确认删除',async()=>{
    await api('/banks/'+b.id,undefined,{},false,'DELETE');
    toast('题库已删除');navigate();
   }));
  activate('formal'+b.id,()=>createExam(key,b.id).catch(e=>toast(e.message)));
 }
 activate('importBank',()=>importDialog(key));
 activate('add',()=>editor());
 function editor(base){
  function field(r={}){
   const kind=r.type||Object.keys(types)[0];
   return `<fieldset>
    <div class="row"><b class="idx"></b><button class="btn plain bad push" data-del type="button">${I('close',16)}移除</button></div>
    <div class="rule-grid">
     <label>考点类型<select name="type">${Object.keys(types).map(k=>opt(k,`${modules[k.split('_')[0]]} · ${types[k].split('，')[0]} (${k})`,kind)).join('')}</select></label>
     ${input('points','分值','type="number" min="1" max="1000" required',r.points||5)}
    </div><small class="hint">${h(types[kind])}</small>
    ${input('label','试题要求（展示给学生）','required maxlength="500"',r.label)}
    <div class="parameters">${params(r)}</div>
   </fieldset>`;
  }
  popup(base?'复制并编辑题库':'新建题库',`<form id="bankForm">
    ${input('name','题库名称','required maxlength="100"',base?base.name+'（副本）':'')}
    <label>操作题素材 ZIP（纯选择题无需上传）<input type="file" name="file" accept=".zip"></label>
    ${base?.hasMaterials?note('已保留原题库的自定义素材。可选择新素材替换。'):''}
    <div id="fields">${(base?base.rules:[{type:'CHOICE_SINGLE'}]).map(field).join('')}</div>
    <div class="between"><div class="row">${btn('addRule','添加操作题','plus','soft')}${btn('addChoice','添加选择题','plus','soft')}</div><b id="tally"></b></div>
    ${foot('保存新题库')}
   </form>`,true);
  const form=$('#bankForm');
  const tally=()=>{
   $$('fieldset .idx').forEach((el,i)=>el.textContent=`考点 ${pad(i+1)}`);
   $('#tally').textContent=`共 ${$$('fieldset').length} 项，${$$('[name=points]').reduce((n,x)=>n+Number(x.value),0)} 分`;
  };
  tally();form.oninput=tally;
  form.onchange=e=>{
   if(e.target.name!=='type')return;
   const box=e.target.closest('fieldset'),kind=e.target.value;
   $('.hint',box).textContent=types[kind];
   $('.parameters',box).innerHTML=params({type:kind});
  };
  form.onclick=e=>{
   const el=e.target.closest('[data-del]');
   if(!el)return;
   if($$('fieldset').length===1){$('.error',form).textContent='题库至少要有一个考点';return}
   el.closest('fieldset').remove();tally();
  };
  activate('addChoice',()=>{
   if($$('fieldset',form).length>=100){$('.error',form).textContent='题库最多 100 项';return}
   $('#fields').insertAdjacentHTML('beforeend',field({type:'CHOICE_SINGLE'}));tally();$('fieldset:last-child [name=label]').focus();
  },dialog);
  activate('addRule',()=>{
   if($$('fieldset').length>=100){$('.error',form).textContent='单个题库最多 100 个考点';return}
   $('#fields').insertAdjacentHTML('beforeend',field());tally();$('fieldset:last-child select').focus();
  },dialog);
  submitForm(form,async(v,f)=>{
   const body=new FormData();body.append('name',v.name.trim());
   if(v.file.name)body.append('file',v.file);
   const rules=$$('fieldset',f).map(el=>Object.fromEntries($$('[name]',el).map(x=>[x.name,x.name==='points'?+x.value:x.value])));
   if(base?.hasMaterials&&!v.file.name)body.append('sourceId',base.id);
   body.append('rules',JSON.stringify(rules));
   await api('/banks',body);toast('题库已保存');navigate();
  });
 }
 $$('[data-clone]').forEach(el=>el.onclick=()=>editor(banks.find(b=>b.id===+el.dataset.clone)));
 $$('[data-view]').forEach(el=>el.onclick=()=>{const b=banks.find(b=>b.id===+el.dataset.view);popup(b.name,ruleList(b.rules),true)});
}
// Authenticated invalidations only. Browsers still read authorized data and retain their polling fallback.
let liveSocket=null,liveTimer,liveRefresh=null,liveOwner='',liveReady=false;
function liveState(){
 const el=$('.network');
 if(el&&!el.classList.contains('down'))el.textContent=liveReady?'实时连接':'定时同步';
}
function endLive(){
 clearInterval(liveTimer);
 liveOwner='';liveReady=false;
 const previous=liveSocket;liveSocket=null;
 if(previous)previous.close();
}
function ensureLive(){
 if(!user){endLive();return}
 if(liveOwner===user.username){liveState();return}
 endLive();liveOwner=user.username;
 const pulse=()=>{
  if(!user||user.username!==liveOwner){endLive();return}
  api('/pulse',undefined,{},true).then(liveState).catch(e=>{
   if(e.status===401&&!current){user=null;endLive();navigate()}
  });
  if(liveSocket?.readyState===1){liveSocket.send('keep');return}
  if(liveSocket?.readyState===0||!window.WebSocket)return;
  try{
   const socket=new WebSocket((location.protocol==='https:'?'wss://':'ws://')+location.host+'/api/live');
   liveSocket=socket;
   socket.onmessage=event=>{
    if(socket!==liveSocket||!user)return;
    if(event.data==='READY'){liveReady=true;liveState();liveRefresh?.('READY');return}
    if(current||dialog.open)return;
    if(student()&&event.data==='EXAM')toast('考试列表已更新');
    liveRefresh?.(event.data);
   };
   socket.onclose=()=>{if(socket===liveSocket){liveSocket=null;liveReady=false;liveState()}};
  }catch{liveReady=false;liveState()}
 };
 pulse();liveTimer=setInterval(pulse,15000);
}
async function roomPage(main,key){
 let room=await api('/room'),busy=false;
 if(!alive(key))return;
 const local=room.demo||localOnly(room.server);
 main.innerHTML=heading('机房连接','查看学生连接状态，或从名册中指定学生下发考试。',btn('refresh','刷新','refresh')+btn('create','下发考试','plus','primary'))+
  `<section class="panel pad room-info"><div><div class="row"><h2>${local?'本机服务已启动':'机房服务已启动'}</h2>${tag('v'+room.version,'blue')}</div>
  <p class="room-url">${h(room.server)}</p><small>${local?'仅供本机使用。跨电脑考试请连接机房网络后启动教师端。':'学生可用浏览器打开此地址。桌面端专用包已写入地址与教师服务的公开证书。'}</small></div>
  <div class="row">${btn('copyRoom','复制地址','copy','soft')}${room.packageReady?link('/api/room/package','下载机房学生端','download','primary'):''}</div></section>
  <section class="panel"><div class="toolbar"><h2 id="roomCount"></h2>
   <div class="row"><select id="connectionFilter" aria-label="连接状态">${opt('','全部连接')+opt('on','在线')+opt('off','离线')}</select>
   ${search('搜索姓名、学号或班级')}</div></div><div id="members"></div>
   <div class="room-foot">45 秒内收到登录或心跳即显示在线。退出登录后移除该会话，断网后状态可能延迟更新。</div>
  </section>`;
 function render(){
  const q=$('#search').value.trim().toLowerCase(),mode=$('#connectionFilter').value;
  const people=room.students.filter(x=>(!mode||x.online===(mode==='on'))&&[x.name,x.clazz,x.username].join(' ').toLowerCase().includes(q));
  $('#roomCount').textContent='学生在线 '+room.students.filter(x=>x.online).length+' / '+room.students.length;
  $('#members').innerHTML=table(['姓名','学号','班级','连接状态','操作'],people.map((x,i)=>
   `<tr><td>${h(x.name)}</td><td>${h(x.username)}</td><td>${h(x.clazz)}</td><td>${x.online?tag('在线','green'):tag('离线','gray')}</td>
    <td><button class="btn soft" data-contact="${i}">点对点下发</button></td></tr>`),'暂无匹配学生');
  $('#members').onclick=event=>{
   const target=event.target.closest('[data-contact]');
   if(target)createExam(key,null,people[+target.dataset.contact]).catch(e=>toast(e.message));
  };
 }
 async function reload(){
  if(busy||!alive(key))return;
  busy=true;
  try{const data=await api('/room');if(alive(key)){room=data;render()}}catch(e){if(alive(key))toast(e.message)}finally{busy=false}
 }
 activate('refresh',reload);
 activate('create',()=>createExam(key).catch(e=>toast(e.message)));
 activate('copyRoom',()=>copyAddress(room.server));
 $('#search').oninput=render;$('#connectionFilter').onchange=render;
 render();liveRefresh=reload;ticker=setInterval(reload,10000);
}
async function navigate(){
 liveRefresh=null;closeTasks();clearInterval(ticker);dialog.close();current=null;
 const key=++routeId;
 if(!entry)return;
 if(!user){endLive();login();return}
 const [page,id,from]=location.hash.slice(1).split('/');
 document.title=`${roles[user.role]}端 · WPS 技能考核`;
 shell(page||'home');ensureLive();window.scrollTo(0,0);
 const main=$('#work');
 try{
  if(/^\d+$/.test(id)){
   if(page==='exam'&&student())return await examPage(main,key,id);
   if(page==='result')return await resultPage(main,key,id,from);
   if(['monitor','analysis'].includes(page)&&!student())return await monitor(main,key,id,page==='analysis');
  }
  if(!student()&&page==='users')return await usersPage(main,key);
  if(!student()&&page==='room')return await roomPage(main,key);
  if(!student()&&page==='banks')return await banksPage(main,key);
  await dashboard(main,key,page==='history');
 }catch(e){
  if(!alive(key))return;
  main.innerHTML=`<section class="panel pad">${empty(e.message)}<div class="row center">${link('#home','返回首页','left')}${btn('retry','重试','refresh','primary')}</div></section>`;
  activate('retry',navigate);
 }
}
window.addEventListener('hashchange',navigate);
async function init(){
 try{
  const info=await api('/entry');
  if(!['STUDENT','TEACHER'].includes(info?.role))throw new Error('登录入口不可用，请重新启动考核服务。');
  entry=info;
 }catch(e){
  app.innerHTML=`<div class="empty">${h(e.message)}${btn('retry','重新连接','refresh','primary')}</div>`;
  activate('retry',()=>location.reload());return;
 }
 try{user=await api('/me')}catch(e){if(e.status!==401)toast(e.message)}
 navigate();
 if(entry.role==='STUDENT'){flushQueue();setInterval(flushQueue,9000)}
}
init();
