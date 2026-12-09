const WebSocket=require('ws'),http=require('http');
const get=u=>new Promise((ok,no)=>http.get(u,r=>{let d='';r.on('data',c=>d+=c);r.on('end',()=>{try{ok(JSON.parse(d))}catch(e){no(e)}})}).on('error',no));
(async()=>{
 const [cmd,expr]=process.argv.slice(2);
 const pages=await get('http://127.0.0.1:9222/json');
 const pg=pages.find(p=>p.type==='page'&&/appassets/.test(p.url))||pages.find(p=>p.type==='page');
 if(!pg)throw Error('no WebView page found');
 const ws=new WebSocket(pg.webSocketDebuggerUrl);
 await new Promise((r,j)=>{ws.on('open',r);ws.on('error',j)});
 let id=0;const pend={};
 ws.on('message',m=>{const d=JSON.parse(m);if(d.id&&pend[d.id]){pend[d.id](d);delete pend[d.id]}});
 const send=(method,params)=>new Promise(r=>{const i=++id;pend[i]=r;ws.send(JSON.stringify({id:i,method,params}))});
 if(cmd==='eval'){
  const r=await send('Runtime.evaluate',{expression:expr,returnByValue:true,awaitPromise:true,userGesture:true});
  if(r.result&&r.result.exceptionDetails)console.log('JS-ERROR '+JSON.stringify(r.result.exceptionDetails.exception&&r.result.exceptionDetails.exception.description||r.result.exceptionDetails.text));
  else console.log(JSON.stringify(r.result&&r.result.result?r.result.result.value:r));
 }
 ws.close();process.exit(0);
})().catch(e=>{console.log('CDP-ERROR '+e.message);process.exit(0)});
