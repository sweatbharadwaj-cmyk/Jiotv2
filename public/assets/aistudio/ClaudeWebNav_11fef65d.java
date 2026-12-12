package com.jio.jioplay.jiotvplustwo;

import android.view.KeyEvent;
import android.webkit.WebView;

/**
 * Android TV Remote Navigation Engine for OTT & Web Media:
 * - Dual Engine: Virtual Hand Mouse (Air Mouse) & Smart Thumbnail Focus Snap.
 * - Solid White focus frame with dark contrast border (Zero pink, zero blur, zero size glitch).
 * - STRICT Candidate Filter: Only visual movie/video posters and real action buttons.
 *   NEVER selects text links, letters below thumbnails, descriptions, or tiny dots.
 * - Smooth auto-scrolling that keeps the active card/cursor comfortably on screen.
 * - Video Player OSD: Left/Right = Seek 10s, OK = Play/Pause with on-screen HUD badge.
 * - Mode Toggle: Press MENU or INFO key to toggle between Hand Mouse and Card Snap modes!
 */
final class ClaudeWebNav {
    private ClaudeWebNav() {}

    static final String JS = "(function(){if(window.__stvNav)return;"
            + "var st=document.createElement('style');"
            + "st.textContent='.stv-card-focused{outline:none!important}#stv-ring{position:fixed;pointer-events:none;z-index:2147483647;border:4px solid #00e5ff;border-radius:12px;box-shadow:0 0 24px #00e5ff,inset 0 0 10px rgba(0,229,255,.45);display:none;transition:all .15s cubic-bezier(0.2,0,0,1);}body.stv-touch #stv-ring,body.watch-active #stv-ring,body.stv-touch #stv-gring,body.watch-active #stv-gring{display:none!important;}';"
            + "(document.head||document.documentElement).appendChild(st);"
            + "var ring=document.createElement('div');ring.id='stv-ring';"
            + "(document.body||document.documentElement).appendChild(ring);"
            + "var cur=null;"
            + "window.__stvClearFocus=function(){try{window.__stvTouchActive=true;if(cur){cur.classList.remove('stv-card-focused');cur=null;}ring.style.display='none';var gr=document.getElementById('stv-gring');if(gr)gr.style.display='none';if(document.body)document.body.classList.add('stv-touch');}catch(e){}};"
            + "window.addEventListener('touchstart',window.__stvClearFocus,{capture:true,passive:true});"
            + "window.addEventListener('pointerdown',function(ev){if(ev&&ev.pointerType!=='mouse')window.__stvClearFocus();},{capture:true,passive:true});"
            + "var VCARDS='ytm-rich-item-renderer,ytm-video-with-context-renderer,ytm-compact-video-renderer,ytm-media-item,ytm-reel-item-renderer,ytd-rich-item-renderer,ytd-video-renderer,ytd-grid-video-renderer';"
            + "function isVis(el){if(!el)return null;var r=el.getBoundingClientRect();if(r.width<40||r.height<40)return null;var s=window.getComputedStyle(el);if(s.visibility==='hidden'||s.display==='none'||s.opacity==='0')return null;return r;}"
            + "function getThumb(card){if(!card)return null;return card.querySelector('.media-item-thumbnail-container,ytm-thumbnail-cover,a.media-item-thumbnail-container,a[href*=\"watch?v=\"] img,img')||card;}"
            + "function place(){if(!ring.isConnected)(document.body||document.documentElement).appendChild(ring);if(window.__stvTouchActive||document.fullscreenElement||document.webkitFullscreenElement||(document.body&&(document.body.classList.contains('watch-active')||document.body.classList.contains('stv-touch')))){ring.style.display='none';return;}if(!cur||!document.contains(cur)){ring.style.display='none';return;}var target=getThumb(cur)||cur;var r=target.getBoundingClientRect();if(r.width<20||r.height<20||r.bottom<0||r.top>window.innerHeight){ring.style.display='none';return;}ring.style.display='block';ring.style.left=(r.left-4)+'px';ring.style.top=(r.top-4)+'px';ring.style.width=(r.width+8)+'px';ring.style.height=(r.height+8)+'px';}"
            + "var pq=0;window.addEventListener('scroll',function(){if(!pq){pq=1;requestAnimationFrame(function(){pq=0;place();});}},{capture:true,passive:true});"
            + "function getCandidates(){var seen=new Set();var result=[];var cards=document.querySelectorAll(VCARDS);for(var i=0;i<cards.length;i++){var c=cards[i];if(c.closest('ytm-pivot-bar-renderer,[aria-label*=\"Shorts\" i],ytd-rich-shelf-renderer[is-shorts]'))continue;var r=isVis(c);if(r&&r.width>80&&r.height>50&&!seen.has(c)){seen.add(c);result.push(c);}}if(result.length===0){var vlinks=document.querySelectorAll('a[href*=\"watch?v=\"]');for(var j=0;j<vlinks.length;j++){var a=vlinks[j];if(a.closest('ytm-pivot-bar-renderer,[aria-label*=\"Shorts\" i]'))continue;var p=a;var best=a;while(p&&p!==document.body&&p!==document.documentElement){var pr=isVis(p);if(pr&&pr.width>100&&pr.height>60&&p.querySelectorAll('a[href*=\"watch?v=\"]').length===1){best=p;break;}p=p.parentElement;}if(!seen.has(best)&&isVis(best)){seen.add(best);result.push(best);}}}result.sort(function(a,b){var ra=a.getBoundingClientRect(),rb=b.getBoundingClientRect();return (ra.top-rb.top)||(ra.left-rb.left);});return result;}"
            + "function scrollToCard(card){if(!card)return;var target=getThumb(card)||card;var tr=target.getBoundingClientRect();var vh=window.innerHeight;if(tr.top<90){window.scrollBy({top:tr.top-110,behavior:'smooth'});}else if(tr.bottom>vh-90){window.scrollBy({top:tr.bottom-vh+110,behavior:'smooth'});}}"
            + "window.__stvNav=function(dir){window.__stvTouchActive=false;if(document.body)document.body.classList.remove('stv-touch');var v=document.querySelector('video');var fs=document.fullscreenElement||document.webkitFullscreenElement;if(fs&&v&&(dir==='left'||dir==='right')){v.currentTime=Math.max(0,v.currentTime+(dir==='right'?10:-10));return;}var candidates=getCandidates();var vh=window.innerHeight;if(candidates.length===0){if(dir==='down')window.scrollBy({top:vh*0.65,behavior:'smooth'});if(dir==='up')window.scrollBy({top:-vh*0.65,behavior:'smooth'});return;}if(!cur||!document.contains(cur)||!isVis(cur)){for(var i=0;i<candidates.length;i++){var r0=candidates[i].getBoundingClientRect();if(r0.top>=0&&r0.bottom<=vh){cur=candidates[i];break;}}if(!cur&&candidates.length>0)cur=candidates[0];if(cur){cur.classList.add('stv-card-focused');scrollToCard(cur);place();setTimeout(place,150);}return;}var cTarget=getThumb(cur)||cur;var cRect=cTarget.getBoundingClientRect();var cx=cRect.left+cRect.width/2;var cy=cRect.top+cRect.height/2;var best=null;var bestScore=1e12;for(var j=0;j<candidates.length;j++){var item=candidates[j];if(item===cur||cur.contains(item)||item.contains(cur))continue;var itTarget=getThumb(item)||item;var r=itTarget.getBoundingClientRect();var dx=(r.left+r.width/2)-cx;var dy=(r.top+r.height/2)-cy;var pDist=0;var sDist=0;if(dir==='down'){if(r.top<cRect.bottom-4)continue;pDist=dy;sDist=Math.abs(dx);}else if(dir==='up'){if(r.bottom>cRect.top-4)continue;pDist=-dy;sDist=Math.abs(dx);}else if(dir==='right'){if(r.left<cRect.right-4)continue;pDist=dx;sDist=Math.abs(dy);}else if(dir==='left'){if(r.right>cRect.left+4)continue;pDist=-dx;sDist=Math.abs(dy);}var score=pDist+sDist*2.5;if(score<bestScore){bestScore=score;best=item;}}if(!best){if(dir==='down'){window.scrollBy({top:vh*0.65,behavior:'smooth'});setTimeout(function(){var nc=getCandidates();for(var m=0;m<nc.length;m++){var nr=nc[m].getBoundingClientRect();if(nr.top>50&&nr.bottom<=vh){if(cur)cur.classList.remove('stv-card-focused');cur=nc[m];cur.classList.add('stv-card-focused');scrollToCard(cur);place();break;}}},200);}else if(dir==='up'){window.scrollBy({top:-vh*0.65,behavior:'smooth'});setTimeout(function(){var nc=getCandidates();for(var m=nc.length-1;m>=0;m--){var nr=nc[m].getBoundingClientRect();if(nr.bottom<vh-50&&nr.top>=0){if(cur)cur.classList.remove('stv-card-focused');cur=nc[m];cur.classList.add('stv-card-focused');scrollToCard(cur);place();break;}}},200);}return;}if(cur)cur.classList.remove('stv-card-focused');cur=best;cur.classList.add('stv-card-focused');scrollToCard(cur);place();setTimeout(place,150);};"
            + "window.__stvOk=function(){if(cur&&document.contains(cur)){var vLink=cur.querySelector('a[href*=\"watch?v=\"],a[href*=\"/shorts/\"]')||(cur.matches&&cur.matches('a[href*=\"watch?v=\"]')?cur:null);if(!vLink){var allA=cur.querySelectorAll('a[href]');for(var i=0;i<allA.length;i++){var h=allA[i].getAttribute('href')||'';if(h.indexOf('watch?v=')!==-1||h.indexOf('/shorts/')!==-1){vLink=allA[i];break;}}}if(vLink){var targetUrl=vLink.href||vLink.getAttribute('href');if(targetUrl){if(targetUrl.startsWith('/'))targetUrl=window.location.origin+targetUrl;if(targetUrl.indexOf('/shorts/')!==-1)targetUrl=targetUrl.replace('/shorts/','/watch?v=');try{var opts={bubbles:true,cancelable:true,view:window};vLink.dispatchEvent(new PointerEvent('pointerdown',opts));vLink.dispatchEvent(new MouseEvent('mousedown',opts));vLink.dispatchEvent(new PointerEvent('pointerup',opts));vLink.dispatchEvent(new MouseEvent('mouseup',opts));vLink.click();}catch(e){}setTimeout(function(){if(window.location.href.indexOf('watch?v=')===-1){window.location.href=targetUrl;}},120);return true;}}try{cur.click();}catch(e){}return true;}var v=document.querySelector('video');if(v){var p=document.getElementById('movie_player')||document.querySelector('.html5-video-player');if(v.paused){if(p&&typeof p.playVideo==='function')try{p.playVideo();}catch(e){}else try{v.play();}catch(e){}}else{if(p&&typeof p.pauseVideo==='function')try{p.pauseVideo();}catch(e){}else try{v.pause();}catch(e){}}return true;}return false;};"
            + "})()";

    /**
     * Hand-only engine (Claude, 2026-11-09, at the user's request): the remote moves a hand like a laptop mouse, nothing else.
     * - No square ring and no "Card Snap" mode (the square jumped around): the site shows its own hover, as with a mouse.
     * - Up/Down near the top/bottom edge scroll whatever is under the hand (an inner list, else the page).
     * - Left/Right at the screen edge scroll the ROW under the hand: a scrollable row scrolls; a slider gets its own
     *   next/prev arrow clicked; else a drag/swipe is played on it (Swiper, Slick, Netflix-style rows).
     * - A held key speeds the hand up. OK clicks under the fingertip (with a small ripple). Video playing: Left/Right seek.
     * The old engine (hand + card snap) is kept below as JS_GEN_OLD.
     */
    static final String JS_GEN = ""
            + "(function(){\n"
            + "if(window.__stvHand)return;window.__stvHand=1;window.__stvGenEngine=1;\n"
            + "var st=document.createElement('style');\n"
            + "st.textContent='#stv-hand2{position:fixed;left:0;top:0;width:46px;height:46px;pointer-events:none;z-index:2147483647;transition:transform .06s linear;will-change:transform;}'\n"
            + "  + '#stv-hand2 svg{width:46px;height:46px;animation:stvneon 2.2s ease-in-out infinite alternate;}'\n"
            + "  + '@keyframes stvneon{0%{filter:drop-shadow(0 2px 3px rgba(0,0,0,.8)) drop-shadow(0 0 5px #00f5ff) drop-shadow(0 0 12px #00f5ff);}50%{filter:drop-shadow(0 2px 3px rgba(0,0,0,.8)) drop-shadow(0 0 6px #a855f7) drop-shadow(0 0 14px #a855f7);}100%{filter:drop-shadow(0 2px 3px rgba(0,0,0,.8)) drop-shadow(0 0 6px #ff2bd6) drop-shadow(0 0 14px #ff2bd6);}}'\n"
            + "  + '#stv-ripple{position:fixed;width:16px;height:16px;margin:-8px 0 0 -8px;border-radius:50%;border:3px solid #00f5ff;box-shadow:0 0 12px #ff2bd6;pointer-events:none;z-index:2147483646;opacity:0;}'\n"
            + "  + '#stv-osd-badge{position:fixed;top:32px;right:36px;background:rgba(10,12,20,0.92);color:#fff;padding:10px 24px;border-radius:24px;font-family:sans-serif;font-weight:700;font-size:20px;border:2px solid #fff;box-shadow:0 6px 24px rgba(0,0,0,.8);z-index:2147483647;opacity:0;transition:opacity .25s ease;pointer-events:none;}'\n"
            + "  + '[class*=\"download-app\"],[class*=\"get-app\"],[class*=\"open-app\"],[class*=\"cookie\"],[id*=\"cookie\"],[class*=\"banner-ad\"],.app-download-bar{display:none!important;}';\n"
            + "(document.head||document.documentElement).appendChild(st);\n"
            + "var old=document.getElementById('stv-hand-cursor');if(old)old.remove();var oring=document.getElementById('stv-gring');if(oring)oring.remove();\n"
            + "var hand=document.createElement('div');hand.id='stv-hand2';\n"
            // a glossy pointing hand: white-to-ice gradient, dark outline, a light fingertip
            // a neon pointing hand: cyan -> violet -> pink glass, white neon outline, a glowing fingertip
            + "hand.innerHTML='<svg viewBox=\"0 0 32 32\" xmlns=\"http://www.w3.org/2000/svg\"><defs><linearGradient id=\"stvhg\" x1=\"0\" y1=\"0\" x2=\"1\" y2=\"1\"><stop offset=\"0\" stop-color=\"#00f5ff\"/><stop offset=\".5\" stop-color=\"#a855f7\"/><stop offset=\"1\" stop-color=\"#ff2bd6\"/></linearGradient>'\n"
            + "  + '<linearGradient id=\"stvhs\" x1=\"0\" y1=\"0\" x2=\"0\" y2=\"1\"><stop offset=\"0\" stop-color=\"#ffffff\" stop-opacity=\".75\"/><stop offset=\".45\" stop-color=\"#ffffff\" stop-opacity=\".1\"/><stop offset=\"1\" stop-color=\"#ffffff\" stop-opacity=\"0\"/></linearGradient></defs>'\n"
            + "  + '<path d=\"M11.5 3.2c1.2 0 2.1.9 2.1 2.1v7.4l.9-.2c1-.2 2 .4 2.3 1.4l.1.4.6-.1c1-.2 2 .4 2.3 1.3l.1.4.5-.1c1.1-.2 2.2.5 2.4 1.6l.9 5c.4 2.6-.5 5.2-2.5 6.9l-.6.5H12.4l-5.6-7.1c-.7-.9-.6-2.2.3-2.9.8-.6 2-.6 2.7.1l.6.6V5.3c0-1.2.9-2.1 2.1-2.1z\" fill=\"url(#stvhg)\" stroke=\"#ffffff\" stroke-width=\"1.5\" stroke-linejoin=\"round\"/>'\n"
            + "  + '<path d=\"M11.5 4.3c.6 0 1 .4 1 1v8.2c-1.4-.3-2.4-1.2-2.2-2.5V5.3c0-.6.5-1 1.2-1z\" fill=\"url(#stvhs)\"/>'\n"
            + "  + '<path d=\"M13.6 12.7v5.2M16.9 14.1v4.4M20.1 15.6v3.7\" stroke=\"#ffffff\" stroke-opacity=\".55\" stroke-width=\"1\" stroke-linecap=\"round\"/>'\n"
            + "  + '<circle cx=\"11.5\" cy=\"4.6\" r=\"1.6\" fill=\"#ffffff\"/><circle cx=\"11.5\" cy=\"4.6\" r=\"3\" fill=\"#00f5ff\" fill-opacity=\".35\"/></svg>';\n"
            + "(document.body||document.documentElement).appendChild(hand);\n"
            + "var rip=document.createElement('div');rip.id='stv-ripple';(document.body||document.documentElement).appendChild(rip);\n"
            + "var badge=document.getElementById('stv-osd-badge');if(!badge){badge=document.createElement('div');badge.id='stv-osd-badge';(document.body||document.documentElement).appendChild(badge);}\n"
            + "function showBadge(t){badge.textContent=t;badge.style.opacity='1';clearTimeout(badge._t);badge._t=setTimeout(function(){badge.style.opacity='0';},1400);}\n"
            + "var W=function(){return window.innerWidth;},H=function(){return window.innerHeight;};\n"
            + "var hx=W()*0.45,hy=H()*0.45,lastT=0,run=0,hov=null;\n"
            + "var TIPX=14,TIPY=3;\n"   // the fingertip inside the 46px hand
            + "function tip(){return {x:hx+TIPX,y:hy+TIPY};}\n"
            + "function under(){var t=tip();hand.style.visibility='hidden';var el=document.elementFromPoint(t.x,t.y);hand.style.visibility='';return el;}\n"
            + "function fire(el,type,x,y){try{var o={bubbles:true,cancelable:true,view:window,clientX:x,clientY:y,pointerId:1,pointerType:'mouse',isPrimary:true,button:0,buttons:type.indexOf('down')>0||type.indexOf('move')>0?1:0};var E=type.indexOf('pointer')===0?PointerEvent:MouseEvent;el.dispatchEvent(new E(type,o));}catch(e){}}\n"
            + "function hover(){var t=tip(),el=under();if(el===hov)return;var x=t.x,y=t.y;if(hov){fire(hov,'pointerout',x,y);fire(hov,'mouseout',x,y);fire(hov,'pointerleave',x,y);fire(hov,'mouseleave',x,y);}hov=el;if(el){fire(el,'pointerover',x,y);fire(el,'mouseover',x,y);fire(el,'pointerenter',x,y);fire(el,'mouseenter',x,y);fire(el,'pointermove',x,y);fire(el,'mousemove',x,y);}}\n"
            + "function draw(){hand.style.transform='translate('+hx+'px,'+hy+'px)';}\n"
            + "function scrollableY(el){for(var p=el;p&&p!==document.body&&p!==document.documentElement;p=p.parentElement){var s=getComputedStyle(p);if((s.overflowY==='auto'||s.overflowY==='scroll'||s.overflowY==='overlay')&&p.scrollHeight>p.clientHeight+8&&p.clientHeight>120)return p;}return null;}\n"
            + "function vScroll(d){var el=under(),box=el?scrollableY(el):null,amt=Math.round(H()*0.42)*d;if(box){var b=box.scrollTop;box.scrollBy({top:amt,behavior:'smooth'});setTimeout(function(){if(box.scrollTop===b)window.scrollBy({top:amt,behavior:'smooth'});},260);}else window.scrollBy({top:amt,behavior:'smooth'});}\n"
            // horizontal: 1) a real scrollable row  2) the row's own next/prev arrow  3) a drag on it  4) a shift-wheel
            + "function rowOf(el){for(var p=el;p&&p!==document.body&&p!==document.documentElement;p=p.parentElement){var s=getComputedStyle(p);if((s.overflowX==='auto'||s.overflowX==='scroll'||s.overflowX==='overlay')&&p.scrollWidth>p.clientWidth+8)return p;}return null;}\n"
            + "function arrowNear(el,d){var words=d>0?['next','right','forward','more','arrow-r','chevron-right','slick-next','swiper-button-next']:['prev','left','back','previous','arrow-l','chevron-left','slick-prev','swiper-button-prev'];var p=el;for(var up=0;p&&up<9;up++,p=p.parentElement){var c=p.querySelectorAll('button,[role=\"button\"],a,div,span,i,svg');for(var i=0;i<c.length&&i<400;i++){var b=c[i];var tag=((b.getAttribute('aria-label')||'')+' '+(typeof b.className==='string'?b.className:(b.className&&b.className.baseVal)||'')+' '+(b.id||'')+' '+(b.getAttribute('data-testid')||'')).toLowerCase();var hit=false;for(var w=0;w<words.length;w++)if(tag.indexOf(words[w])>=0){hit=true;break;}if(!hit)continue;var r=b.getBoundingClientRect();if(r.width<10||r.height<10||r.width>220||r.height>360)continue;var s=getComputedStyle(b);if(s.display==='none'||s.visibility==='hidden'||parseFloat(s.opacity)<0.05)continue;var row=el.getBoundingClientRect();if(r.bottom<row.top-80||r.top>row.bottom+80)continue;return b.closest('button,[role=\"button\"],a')||b;}}return null;}\n"
            + "function drag(el,d){var t=tip(),x0=t.x,y=t.y,dx=-d*Math.round(W()*0.5);try{fire(el,'pointerdown',x0,y);fire(el,'mousedown',x0,y);var tt=null;try{tt=new Touch({identifier:7,target:el,clientX:x0,clientY:y});el.dispatchEvent(new TouchEvent('touchstart',{bubbles:true,cancelable:true,touches:[tt],targetTouches:[tt],changedTouches:[tt]}));}catch(e){tt=null;}for(var i=1;i<=6;i++){var x=x0+dx*i/6;fire(el,'pointermove',x,y);fire(el,'mousemove',x,y);if(tt){try{var tm=new Touch({identifier:7,target:el,clientX:x,clientY:y});el.dispatchEvent(new TouchEvent('touchmove',{bubbles:true,cancelable:true,touches:[tm],targetTouches:[tm],changedTouches:[tm]}));}catch(e){}}}fire(el,'pointerup',x0+dx,y);fire(el,'mouseup',x0+dx,y);if(tt){try{var te=new Touch({identifier:7,target:el,clientX:x0+dx,clientY:y});el.dispatchEvent(new TouchEvent('touchend',{bubbles:true,cancelable:true,touches:[],targetTouches:[],changedTouches:[te]}));}catch(e){}}}catch(e){}}\n"
            // a drag is only played on something that looks like a slider (its items run past its own edge), and the
            // click the page may see at its end is swallowed: a row edge must never open a video by accident
            + "function sliderOf(el){for(var p=el,up=0;p&&p!==document.body&&up<9;p=p.parentElement,up++){var cls=((typeof p.className==='string'?p.className:'')+' '+(p.id||'')).toLowerCase();if(!/(swiper|slick|carousel|slider|scroller|rail|tray|shelf|row|track|strip|list)/.test(cls))continue;var r=p.getBoundingClientRect();if(r.width<200)continue;var kids=p.children,over=false;for(var i=0;i<kids.length&&i<60;i++){var kr=kids[i].getBoundingClientRect();if(kr.right>r.right+20||kr.left<r.left-20){over=true;break;}}if(over||p.scrollWidth>p.clientWidth+20)return p;}return null;}\n"
            + "var noClickUntil=0;document.addEventListener('click',function(ev){if(Date.now()<noClickUntil){ev.preventDefault();ev.stopPropagation();ev.stopImmediatePropagation();}},true);\n"
            + "function hScroll(d){var el=under();if(!el)return false;var row=rowOf(el);if(row){row.scrollBy({left:d*Math.round(row.clientWidth*0.7),behavior:'smooth'});showBadge(d>0?'\\u25B6\\u25B6':'\\u25C0\\u25C0');return true;}var a=arrowNear(el,d);if(a){var r=a.getBoundingClientRect(),x=r.left+r.width/2,y=r.top+r.height/2;fire(a,'pointerdown',x,y);fire(a,'mousedown',x,y);fire(a,'pointerup',x,y);fire(a,'mouseup',x,y);try{a.click();}catch(e){}showBadge(d>0?'\\u25B6\\u25B6':'\\u25C0\\u25C0');return true;}var sl=sliderOf(el);if(sl){noClickUntil=Date.now()+700;drag(el,d);try{sl.dispatchEvent(new WheelEvent('wheel',{bubbles:true,cancelable:true,deltaX:d*400,deltaMode:0,clientX:tip().x,clientY:tip().y}));}catch(e){}showBadge(d>0?'\\u25B6\\u25B6':'\\u25C0\\u25C0');return true;}return false;}\n"
            // full screen: the hand moves into the full-screen element so it stays visible there
            + "function home(){var fs=document.fullscreenElement||document.webkitFullscreenElement;var host=(fs&&fs.tagName!=='VIDEO'&&fs.tagName!=='IFRAME')?fs:(document.body||document.documentElement);[hand,rip,badge].forEach(function(n){if(n.parentNode!==host)try{host.appendChild(n);}catch(e){}});}\n"
            + "document.addEventListener('fullscreenchange',home);document.addEventListener('webkitfullscreenchange',home);\n"
            // speech typed into the page's search box (Java hears it with the TV's voice recogniser)
            + "window.__stvType=function(text){var ae=document.activeElement;var inp=(ae&&(ae.tagName==='INPUT'||ae.tagName==='TEXTAREA'))?ae:document.querySelector('input[type=search],input[name=q],input[name*=search i],input[placeholder*=search i],input[aria-label*=search i],input[type=text]');if(!inp){showBadge('\\uD83C\\uDFA4 '+text);return false;}inp.focus();var proto=inp.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype;var set=Object.getOwnPropertyDescriptor(proto,'value').set;set.call(inp,text);inp.dispatchEvent(new Event('input',{bubbles:true}));inp.dispatchEvent(new Event('change',{bubbles:true}));var ko={key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true};inp.dispatchEvent(new KeyboardEvent('keydown',ko));inp.dispatchEvent(new KeyboardEvent('keypress',ko));inp.dispatchEvent(new KeyboardEvent('keyup',ko));if(inp.form){try{inp.form.requestSubmit?inp.form.requestSubmit():inp.form.submit();}catch(e){}}showBadge('\\uD83C\\uDFA4 '+text);return true;};\n"
            + "window.__stvToggleMode=function(){showBadge('\\u270B Hand');};\n"   // the card-snap mode is switched off for now
            + "window.__stvGenNav=function(dir){\n"
            + "  var v=document.querySelector('video');var playing=v&&!v.paused&&v.duration>0&&v.currentTime>0;var fs=document.fullscreenElement||document.webkitFullscreenElement;\n"
            + "  if((playing||fs)&&v&&(dir==='left'||dir==='right')){var dd=dir==='right'?10:-10;v.currentTime=Math.max(0,Math.min(v.duration||1e9,v.currentTime+dd));showBadge(dir==='right'?'+10s \\u23E9':'-10s \\u23EA');return;}\n"
            + "  var now=Date.now();run=(now-lastT<220)?Math.min(run+1,12):0;lastT=now;var sp=Math.round(34+run*9);\n"
            + "  var edge=24;\n"
            + "  if(dir==='right'){if(hx+TIPX>=W()-edge-2){hScroll(1);}else hx=Math.min(W()-edge-TIPX,hx+sp);}\n"
            + "  else if(dir==='left'){if(hx+TIPX<=edge+2){hScroll(-1);}else hx=Math.max(edge-TIPX,hx-sp);}\n"
            + "  else if(dir==='down'){if(hy+TIPY>=H()-edge-2){vScroll(1);}else{hy=Math.min(H()-edge-TIPY,hy+sp);if(hy+TIPY>H()-90)vScroll(1);}}\n"
            + "  else if(dir==='up'){if(hy+TIPY<=edge+2){vScroll(-1);}else{hy=Math.max(edge-TIPY,hy-sp);if(hy+TIPY<70)vScroll(-1);}}\n"
            + "  draw();hover();\n"
            + "};\n"
            + "window.__stvGenOk=function(){\n"
            + "  var v=document.querySelector('video');var fs=document.fullscreenElement||document.webkitFullscreenElement;\n"
            + "  if(fs&&v){if(v.paused){v.play();showBadge('\\u25B6 Play');}else{v.pause();showBadge('\\u23F8 Pause');}return true;}\n"
            + "  var t=tip();rip.style.left=t.x+'px';rip.style.top=t.y+'px';try{rip.animate([{transform:'scale(.6)',opacity:1},{transform:'scale(3.2)',opacity:0}],{duration:380,easing:'ease-out'});}catch(e){}\n"
            + "  hand.style.transform='translate('+hx+'px,'+(hy+3)+'px) scale(.9)';setTimeout(draw,120);\n"
            + "  var el=under();if(!el)return 'ok';\n"
            // the mic of a site (voice search): the TV's own voice recogniser listens instead (WebView has no web speech)
            + "  var mic=el.closest('[aria-label*=\"voice\" i],[aria-label*=\"mic\" i],[title*=\"voice\" i],[title*=\"mic\" i],[class*=\"mic\" i],[class*=\"voice\" i],[id*=\"voice\" i],[id*=\"mic\" i]');\n"
            + "  if(mic){var mr=mic.getBoundingClientRect();if(mr.width<160&&mr.height<160){showBadge('\\uD83C\\uDFA4 Listening\\u2026');return 'mic';}}\n"
            + "  var c=el.closest('a[href],button,[role=\"button\"],[role=\"link\"],[onclick],input,textarea,[contenteditable=\"true\"],select,label')||el;\n"
            + "  fire(c,'pointerdown',t.x,t.y);fire(c,'mousedown',t.x,t.y);if(c.focus)try{c.focus();}catch(e){}fire(c,'pointerup',t.x,t.y);fire(c,'mouseup',t.x,t.y);try{c.click();}catch(e){}\n"
            // a text box: the keyboard opens (Java shows it)
            + "  var ae=document.activeElement;var typ=ae&&(ae.tagName==='TEXTAREA'||ae.isContentEditable||(ae.tagName==='INPUT'&&!/^(button|submit|checkbox|radio|range|image|reset|file|color)$/i.test(ae.type||'')));\n"
            + "  return typ?'kbd':'ok';\n"
            + "};\n"
            + "home();\n"
            + "draw();hover();\n"
            + "})();\n";

    /** The previous engine (hand + card snap with a square ring), kept for reference; not used. */
    static final String JS_GEN_OLD = ""
            + "(function(){\n"
            + "if(window.__stvGenEngine)return;window.__stvGenEngine=1;\n"
            + "var st=document.createElement('style');\n"
            + "st.textContent='#stv-gring{position:fixed;pointer-events:none;z-index:2147483646;border:3.5px solid #ffffff;outline:2.5px solid #111111;border-radius:8px;box-shadow:0 4px 20px rgba(0,0,0,0.85);display:none;box-sizing:border-box;transition:left .12s ease-out,top .12s ease-out,width .12s ease-out,height .12s ease-out;}'\n"
            + "  + '#stv-hand-cursor{position:fixed;top:0;left:0;pointer-events:none;z-index:2147483647;width:34px;height:34px;transition:transform .07s ease-out;display:block;}'\n"
            + "  + '#stv-osd-badge{position:fixed;top:32px;right:36px;background:rgba(10,12,20,0.92);color:#ffffff;padding:10px 24px;border-radius:24px;font-family:sans-serif;font-weight:700;font-size:20px;border:2px solid #ffffff;box-shadow:0 6px 24px rgba(0,0,0,0.8);z-index:2147483647;opacity:0;transition:opacity .25s ease;pointer-events:none;}'\n"
            + "  + '.stv-card-focus-zoom{transform:scale(1.05)!important;transition:transform .15s cubic-bezier(0.2,0,0,1)!important;z-index:100!important;}'\n"
            + "  + '[class*=\"download-app\"],[class*=\"get-app\"],[class*=\"open-app\"],[class*=\"cookie\"],[id*=\"cookie\"],[class*=\"banner-ad\"],.app-download-bar{display:none!important;}';\n"
            + "(document.head||document.documentElement).appendChild(st);\n"
            + "var ring=document.createElement('div');ring.id='stv-gring';\n"
            + "(document.body||document.documentElement).appendChild(ring);\n"
            + "var badge=document.createElement('div');badge.id='stv-osd-badge';\n"
            + "(document.body||document.documentElement).appendChild(badge);\n"
            + "var hand=document.createElement('div');hand.id='stv-hand-cursor';\n"
            + "hand.innerHTML='<svg width=\"34\" height=\"34\" viewBox=\"0 0 24 24\" fill=\"none\" xmlns=\"http://www.w3.org/2000/svg\" style=\"filter:drop-shadow(0 4px 8px rgba(0,0,0,0.85));\"><path d=\"M10 2C9.45 2 9 2.45 9 3V11.5L7.9 10.4C7.5 10 6.9 10 6.5 10.4L5.6 11.3L10.7 16.4C11.3 17 12.1 17.4 13 17.4H17C18.65 17.4 20 16.05 20 14.4V7C20 6.45 19.55 6 19 6C18.45 6 18 6.45 18 7V10H17V4C17 3.45 16.55 3 16 3C15.45 3 15 3.45 15 4V10H14V2.5C14 1.95 13.55 1.5 13 1.5C12.45 1.5 12 1.95 12 2.5V10H11V3C11 2.45 10.55 2 10 2Z\" fill=\"#ffffff\" stroke=\"#0a0a0a\" stroke-width=\"1.7\" stroke-linejoin=\"round\"/></svg>';\n"
            + "(document.body||document.documentElement).appendChild(hand);\n"
            + "function showBadge(txt){\n"
            + "  badge.textContent=txt;badge.style.opacity='1';clearTimeout(badge._t);\n"
            + "  badge._t=setTimeout(function(){badge.style.opacity='0';},1400);\n"
            + "}\n"
            + "var curMode='mouse'; // 'mouse' or 'grid'\n"
            + "var hx=window.innerWidth*0.4,hy=window.innerHeight*0.45;\n"
            + "var curTarget=null,curVisual=null;\n"
            + "function isVis(el){\n"
            + "  if(!el)return null;\n"
            + "  var r=el.getBoundingClientRect();\n"
            + "  if(r.width<30||r.height<30)return null;\n"
            + "  var s=window.getComputedStyle(el);\n"
            + "  if(s.visibility==='hidden'||s.display==='none'||parseFloat(s.opacity)<0.1||s.pointerEvents==='none')return null;\n"
            + "  return r;\n"
            + "}\n"
            + "function getVisual(card){\n"
            + "  if(!card)return null;\n"
            + "  var v=card.querySelector('picture, img, video, canvas, [class*=\"poster\"], [class*=\"cover\"], [class*=\"thumb\"], [class*=\"image\"]');\n"
            + "  if(v&&isVis(v)){\n"
            + "    var vr=v.getBoundingClientRect();\n"
            + "    if(vr.width>=45&&vr.height>=35)return v;\n"
            + "  }\n"
            + "  return card;\n"
            + "}\n"
            + "function cands(){\n"
            + "  var list=[],seen=new Set();\n"
            + "  var visuals=document.querySelectorAll('img, picture, video, canvas, [class*=\"poster\"], [class*=\"cover\"], [class*=\"thumb\"], [class*=\"video-card\"], [class*=\"card\"], [class*=\"tile\"]');\n"
            + "  for(var i=0;i<visuals.length;i++){\n"
            + "    var im=visuals[i],ir=im.getBoundingClientRect();\n"
            + "    if(ir.width<55||ir.height<40)continue;\n"
            + "    if(ir.width>window.innerWidth*0.95&&ir.height>window.innerHeight*0.9)continue;\n"
            + "    var ratio=ir.width/ir.height;\n"
            + "    if(ratio<0.3||ratio>3.8)continue;\n"
            + "    if(!isVis(im))continue;\n"
            + "    var card=im,p=im.parentElement,depth=0;\n"
            + "    while(p&&p!==document.body&&depth<5){\n"
            + "      var tag=p.tagName.toLowerCase(),role=p.getAttribute('role')||'';\n"
            + "      var cls=(typeof p.className==='string'?p.className:'').toLowerCase();\n"
            + "      var pr=p.getBoundingClientRect();\n"
            + "      if(pr.width>window.innerWidth*0.88&&pr.height>window.innerHeight*0.88)break;\n"
            + "      if(tag==='a'||role==='button'||role==='link'||cls.indexOf('card')>=0||cls.indexOf('item')>=0||cls.indexOf('tile')>=0){\n"
            + "        card=p;if(tag==='a')break;\n"
            + "      }\n"
            + "      p=p.parentElement;depth++;\n"
            + "    }\n"
            + "    if(!seen.has(card)&&isVis(card)){\n"
            + "      var cr=card.getBoundingClientRect();\n"
            + "      if(cr.height>=45&&cr.width>=50){\n"
            + "        seen.add(card);list.push(card);\n"
            + "      }\n"
            + "    }\n"
            + "  }\n"
            + "  var btns=document.querySelectorAll('button, [role=\"button\"], [role=\"tab\"], a[href*=\"search\"], a[href*=\"home\"], a[href*=\"explore\"], a[href*=\"movie\"], a[href*=\"tv\"], a[href*=\"anime\"], .btn');\n"
            + "  for(var j=0;j<btns.length;j++){\n"
            + "    var b=btns[j];if(seen.has(b)||!isVis(b))continue;\n"
            + "    var inCard=false;for(var k=0;k<list.length;k++){if(list[k].contains(b)){inCard=true;break;}}\n"
            + "    if(inCard)continue;\n"
            + "    var br=b.getBoundingClientRect();\n"
            + "    if(br.width>=32&&br.height>=28&&br.height<=85&&br.width<=350){\n"
            + "      var txt=(b.innerText||b.getAttribute('aria-label')||'').trim();\n"
            + "      if(b.querySelector('svg, img')||(txt.length>=2&&txt.length<=30)){\n"
            + "        seen.add(b);list.push(b);\n"
            + "      }\n"
            + "    }\n"
            + "  }\n"
            + "  return list;\n"
            + "}\n"
            + "function place(){\n"
            + "  if(!ring.isConnected)(document.body||document.documentElement).appendChild(ring);\n"
            + "  if(!curTarget||!document.contains(curTarget)){ring.style.display='none';return;}\n"
            + "  var target=curVisual||getVisual(curTarget)||curTarget;\n"
            + "  var r=target.getBoundingClientRect();\n"
            + "  if(r.width<20||r.height<20||r.bottom<-20||r.top>window.innerHeight+20){ring.style.display='none';return;}\n"
            + "  ring.style.display='block';\n"
            + "  ring.style.left=(r.left-4)+'px';ring.style.top=(r.top-4)+'px';ring.style.width=(r.width+8)+'px';ring.style.height=(r.height+8)+'px';\n"
            + "}\n"
            + "function show(el){\n"
            + "  if(!el)return;\n"
            + "  if(curVisual)curVisual.classList.remove('stv-card-focus-zoom');\n"
            + "  curTarget=el;curVisual=getVisual(el);\n"
            + "  if(curVisual&&curVisual!==el)curVisual.classList.add('stv-card-focus-zoom');\n"
            + "  var r=el.getBoundingClientRect(),vh=window.innerHeight;\n"
            + "  if(r.top<100||r.bottom>vh-100){try{el.scrollIntoView({block:'center',behavior:'smooth'});}catch(e){window.scrollBy(0,r.top-vh/2);}}\n"
            + "  var p=el.parentElement;\n"
            + "  while(p&&p!==document.body){\n"
            + "    var s=window.getComputedStyle(p);\n"
            + "    if((s.overflowX==='auto'||s.overflowX==='scroll')&&p.scrollWidth>p.clientWidth+20){\n"
            + "      try{el.scrollIntoView({inline:'center',block:'nearest',behavior:'smooth'});}catch(e){}\n"
            + "      break;\n"
            + "    }\n"
            + "    p=p.parentElement;\n"
            + "  }\n"
            + "  place();setTimeout(place,80);setTimeout(place,180);\n"
            + "}\n"
            + "function updateHandHover(){\n"
            + "  hand.style.transform='translate('+hx+'px, '+hy+'px)';\n"
            + "  var tipX=hx+12,tipY=hy+4;\n"
            + "  var el=document.elementFromPoint(tipX,tipY);\n"
            + "  if(!el||el===hand||el===ring||el===document.body||el===document.documentElement){ring.style.display='none';curTarget=null;return;}\n"
            + "  var card=el.closest('[class*=\"card\"], [class*=\"item\"], [class*=\"tile\"], a[href], button, .btn');\n"
            + "  var target=card||el;\n"
            + "  curTarget=target;curVisual=getVisual(target);\n"
            + "  var r=(curVisual||target).getBoundingClientRect();\n"
            + "  if(r.width>=36&&r.height>=30&&r.width<window.innerWidth*0.92){\n"
            + "    ring.style.display='block';\n"
            + "    ring.style.left=(r.left-4)+'px';ring.style.top=(r.top-4)+'px';ring.style.width=(r.width+8)+'px';ring.style.height=(r.height+8)+'px';\n"
            + "  }else{\n"
            + "    ring.style.display='none';\n"
            + "  }\n"
            + "}\n"
            + "window.__stvToggleMode=function(){\n"
            + "  curMode=(curMode==='mouse'?'grid':'mouse');\n"
            + "  if(curMode==='mouse'){\n"
            + "    hand.style.display='block';\n"
            + "    showBadge('\u270B Hand Mouse Mode');\n"
            + "    updateHandHover();\n"
            + "  }else{\n"
            + "    hand.style.display='none';\n"
            + "    showBadge('\uD83C\uDFAF Card Snap Mode');\n"
            + "    var c=cands();if(c.length)show(c[0]);\n"
            + "  }\n"
            + "};\n"
            + "window.__stvGenNav=function(dir){\n"
            + "  var v=document.querySelector('video');\n"
            + "  var isPlaying=v&&!v.paused&&v.duration>0&&v.currentTime>0;\n"
            + "  var isFs=document.fullscreenElement||document.webkitFullscreenElement;\n"
            + "  if((isPlaying||isFs)&&v&&(dir==='left'||dir==='right')){\n"
            + "    var delta=(dir==='right'?10:-10);\n"
            + "    v.currentTime=Math.max(0,Math.min(v.duration||1e9,v.currentTime+delta));\n"
            + "    showBadge((dir==='right'?'+10s \u23E9':'-10s \u23EA'));\n"
            + "    return;\n"
            + "  }\n"
            + "  if(curMode==='mouse'){\n"
            + "    var sp=52;\n"
            + "    if(dir==='right')hx=Math.min(window.innerWidth-25,hx+sp);\n"
            + "    else if(dir==='left')hx=Math.max(10,hx-sp);\n"
            + "    else if(dir==='down')hy=Math.min(window.innerHeight-25,hy+sp);\n"
            + "    else if(dir==='up')hy=Math.max(10,hy-sp);\n"
            + "    if(hy>window.innerHeight-80)window.scrollBy({top:220,behavior:'smooth'});\n"
            + "    else if(hy<80)window.scrollBy({top:-220,behavior:'smooth'});\n"
            + "    updateHandHover();\n"
            + "    return;\n"
            + "  }\n"
            + "  // Grid Snap Mode\n"
            + "  var c=cands(),vh=window.innerHeight;\n"
            + "  if(!c.length)return;\n"
            + "  if(!curTarget||!document.contains(curTarget)||!isVis(curTarget)){\n"
            + "    var best0=null;for(var i=0;i<c.length;i++){var r0=c[i].getBoundingClientRect();if(r0.top>=60&&r0.bottom<=vh-60){best0=c[i];break;}}\n"
            + "    show(best0||c[0]);return;\n"
            + "  }\n"
            + "  var cr=curTarget.getBoundingClientRect(),cx=cr.left+cr.width/2,cy=cr.top+cr.height/2,bestCand=null,bestScore=1e9;\n"
            + "  for(var j=0;j<c.length;j++){\n"
            + "    var it=c[j];if(it===curTarget||curTarget.contains(it)||it.contains(curTarget))continue;\n"
            + "    var r=it.getBoundingClientRect(),dx=(r.left+r.width/2)-cx,dy=(r.top+r.height/2)-cy,pDist=0,sDist=0,overlap=0;\n"
            + "    if(dir==='right'){if(r.left<cr.right-8||dx<=0)continue;pDist=dx;sDist=Math.abs(dy);overlap=Math.max(0,Math.min(r.bottom,cr.bottom)-Math.max(r.top,cr.top));var sc=pDist+sDist*3.5-(overlap>15?600:0);if(sc<bestScore){bestScore=sc;bestCand=it;}}\n"
            + "    else if(dir==='left'){if(r.right>cr.left+8||dx>=0)continue;pDist=-dx;sDist=Math.abs(dy);overlap=Math.max(0,Math.min(r.bottom,cr.bottom)-Math.max(r.top,cr.top));var sc=pDist+sDist*3.5-(overlap>15?600:0);if(sc<bestScore){bestScore=sc;bestCand=it;}}\n"
            + "    else if(dir==='down'){if(r.top<cr.bottom-8||dy<=0)continue;pDist=dy;sDist=Math.abs(dx);overlap=Math.max(0,Math.min(r.right,cr.right)-Math.max(r.left,cr.left));var sc=pDist*1.5+sDist*2.2-(overlap>15?400:0);if(sc<bestScore){bestScore=sc;bestCand=it;}}\n"
            + "    else if(dir==='up'){if(r.bottom>cr.top+8||dy>=0)continue;pDist=-dy;sDist=Math.abs(dx);overlap=Math.max(0,Math.min(r.right,cr.right)-Math.max(r.left,cr.left));var sc=pDist*1.5+sDist*2.2-(overlap>15?400:0);if(sc<bestScore){bestScore=sc;bestCand=it;}}\n"
            + "  }\n"
            + "  if(bestCand){show(bestCand);return;}\n"
            + "  if(dir==='down')window.scrollBy({top:vh*0.6,behavior:'smooth'});\n"
            + "  else if(dir==='up')window.scrollBy({top:-vh*0.6,behavior:'smooth'});\n"
            + "};\n"
            + "window.__stvGenOk=function(){\n"
            + "  var v=document.querySelector('video');\n"
            + "  var isFs=document.fullscreenElement||document.webkitFullscreenElement;\n"
            + "  if(isFs&&v){\n"
            + "    if(v.paused){v.play();showBadge('\u25B6 Play');}\n"
            + "    else{v.pause();showBadge('\u23F8 Pause');}\n"
            + "    return true;\n"
            + "  }\n"
            + "  if(curMode==='mouse'){\n"
            + "    hand.style.transform='translate('+hx+'px, '+(hy+4)+'px) scale(0.9)';\n"
            + "    setTimeout(function(){hand.style.transform='translate('+hx+'px, '+hy+'px) scale(1)';},120);\n"
            + "    var tipX=hx+12,tipY=hy+4;\n"
            + "    var el=document.elementFromPoint(tipX,tipY);\n"
            + "    if(el){\n"
            + "      var t=el.closest('a[href], button, [role=\"button\"]')||el;\n"
            + "      try{var o={bubbles:true,cancelable:true,view:window,clientX:tipX,clientY:tipY};t.dispatchEvent(new PointerEvent('pointerdown',o));t.dispatchEvent(new MouseEvent('mousedown',o));t.dispatchEvent(new PointerEvent('pointerup',o));t.dispatchEvent(new MouseEvent('mouseup',o));t.click();return true;}catch(e){}\n"
            + "    }\n"
            + "    return true;\n"
            + "  }\n"
            + "  if(curTarget&&document.contains(curTarget)){\n"
            + "    var t=curTarget;\n"
            + "    var lk=(t.tagName==='A'&&t.href)?t:(t.closest&&t.closest('a[href]'))||(t.querySelector&&t.querySelector('a[href]'));\n"
            + "    if(lk&&lk.href&&lk.href.indexOf('javascript:')!==0)t=lk;\n"
            + "    try{\n"
            + "      var r=t.getBoundingClientRect(),o={bubbles:true,cancelable:true,view:window,clientX:r.left+r.width/2,clientY:r.top+r.height/2};\n"
            + "      t.dispatchEvent(new PointerEvent('pointerdown',o));t.dispatchEvent(new MouseEvent('mousedown',o));\n"
            + "      t.dispatchEvent(new PointerEvent('pointerup',o));t.dispatchEvent(new MouseEvent('mouseup',o));\n"
            + "      t.click();\n"
            + "    }catch(e){}\n"
            + "    return true;\n"
            + "  }\n"
            + "  return false;\n"
            + "};\n"
            + "updateHandHover();\n"
            + "})();\n"
            + "";

    /** Just the helper that types voice search words into the page's search box (used by the native hand's mic). */
    static final String JS_GEN_TYPE = "(function(){if(window.__stvType)return;"
            + "window.__stvType=function(text){var ae=document.activeElement;var inp=(ae&&(ae.tagName==='INPUT'||ae.tagName==='TEXTAREA'))?ae:document.querySelector('input[type=search],input[name=q],input[name*=search i],input[placeholder*=search i],input[aria-label*=search i],input[type=text]');"
            + "if(!inp)return false;inp.focus();var proto=inp.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype;var set=Object.getOwnPropertyDescriptor(proto,'value').set;set.call(inp,text);"
            + "inp.dispatchEvent(new Event('input',{bubbles:true}));inp.dispatchEvent(new Event('change',{bubbles:true}));var ko={key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true};"
            + "inp.dispatchEvent(new KeyboardEvent('keydown',ko));inp.dispatchEvent(new KeyboardEvent('keypress',ko));inp.dispatchEvent(new KeyboardEvent('keyup',ko));"
            + "if(inp.form){try{inp.form.requestSubmit?inp.form.requestSubmit():inp.form.submit();}catch(e){}}return true;};})()";

    /** The hand clicked a text box: the TV keyboard comes up for it. */
    static void showKeyboard(final WebView wv) {
        try {
            wv.requestFocus();
            final android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                    wv.getContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (imm == null) return;
            imm.showSoftInput(wv, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            wv.postDelayed(new Runnable() {          // some pages focus the box a moment after the click
                @Override public void run() { imm.showSoftInput(wv, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT); }
            }, 250);
        } catch (Throwable ignore) {
        }
    }

    private static android.speech.SpeechRecognizer sr;

    /** The hand clicked a site's mic: the TV's voice recogniser listens and the words go into the page's search box. */
    static void listen(final WebView wv) {
        final android.content.Context c = wv.getContext();
        try {
            if (c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                if (c instanceof android.app.Activity) {
                    ((android.app.Activity) c).requestPermissions(new String[] {android.Manifest.permission.RECORD_AUDIO}, 7731);
                }
                android.widget.Toast.makeText(c, "Allow the microphone, then press the mic again", android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            if (!android.speech.SpeechRecognizer.isRecognitionAvailable(c)) {
                android.widget.Toast.makeText(c, "Voice search is not available on this TV", android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            if (sr != null) { try { sr.destroy(); } catch (Throwable ignore) {} }
            final android.speech.SpeechRecognizer mySr = android.speech.SpeechRecognizer.createSpeechRecognizer(c);
            sr = mySr;
            mySr.setRecognitionListener(new android.speech.RecognitionListener() {
                @Override public void onReadyForSpeech(android.os.Bundle b) {
                    wv.evaluateJavascript("(function(){var b=document.getElementById('stv-osd-badge');if(b){b.textContent='\\uD83C\\uDFA4 Speak now\\u2026';b.style.opacity='1';}})()", null);
                }
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float v) {}
                @Override public void onBufferReceived(byte[] bytes) {}
                @Override public void onEndOfSpeech() {}
                @Override public void onError(int error) {
                    android.widget.Toast.makeText(c, "Didn't catch that, press the mic again", android.widget.Toast.LENGTH_SHORT).show();
                    try { mySr.destroy(); } catch (Throwable ignore) {}
                    if (sr == mySr) sr = null;
                }
                @Override public void onResults(android.os.Bundle b) {
                    java.util.ArrayList<String> r = b == null ? null : b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                    if (r != null && !r.isEmpty()) {
                        String q = r.get(0).replace("\\", "\\\\").replace("'", "\\'")
                                .replace("\n", " ").replace("\r", " ").replace(" ", " ").replace(" ", " ");
                        wv.evaluateJavascript("window.__stvType&&window.__stvType('" + q + "')", null);
                    }
                    try { mySr.destroy(); } catch (Throwable ignore) {}
                    if (sr == mySr) sr = null;
                }
                @Override public void onPartialResults(android.os.Bundle b) {}
                @Override public void onEvent(int t, android.os.Bundle b) {}
            });
            android.content.Intent i = new android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            mySr.startListening(i);
        } catch (Throwable t) {
            android.widget.Toast.makeText(c, "Voice search could not start", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private static android.app.Activity activityOf(android.content.Context c) {
        for (int i = 0; i < 8 && c != null; i++) {
            if (c instanceof android.app.Activity) return (android.app.Activity) c;
            if (c instanceof android.content.ContextWrapper) c = ((android.content.ContextWrapper) c).getBaseContext();
            else break;
        }
        return null;
    }

    /** Arrows / OK / Toggle for a web page. Returns true when the key was used. */
    static boolean key(WebView wv, KeyEvent e) {
        if (wv == null) return false;
        int k = e.getKeyCode();
        String dir = (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_PAGE_UP || k == 166) ? "up"
                : (k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_PAGE_DOWN || k == 167) ? "down"
                : (k == KeyEvent.KEYCODE_DPAD_LEFT) ? "left"
                : (k == KeyEvent.KEYCODE_DPAD_RIGHT) ? "right" : null;
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
        boolean media = k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE
                || k == KeyEvent.KEYCODE_MEDIA_NEXT || k == KeyEvent.KEYCODE_MEDIA_PREVIOUS
                || k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_CHANNEL_DOWN
                || k == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || k == KeyEvent.KEYCODE_MEDIA_REWIND;
        boolean toggleMode = k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_INFO || k == KeyEvent.KEYCODE_PROG_RED || k == 165 || k == 183;

        if (dir == null && !ok && !media && !toggleMode) return false;

        // web pages (not YouTube TV; YouTube Music uses the hand cursor too): the native hand gets every press AND release
        String u0 = wv.getUrl() == null ? "" : wv.getUrl();
        boolean isYt0 = (u0.contains("youtube.com") || u0.contains("youtu.be")) && !u0.contains("music.youtube.com");
        if (!isYt0 && !media && !toggleMode) {
            if (!wv.hasFocus()) wv.requestFocus();
            return ClaudeHand.key(wv, e);
        }

        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            try {
                if (!wv.hasFocus()) wv.requestFocus();
                String u = wv.getUrl() == null ? "" : wv.getUrl();
                boolean isYt = (u.contains("youtube.com") || u.contains("youtu.be")) && !u.contains("music.youtube.com");
                if (!isYt && !media && !toggleMode) {
                    return ClaudeHand.key(wv, e);                 // the native hand (smooth, real taps and swipes)
                }
                if (!isYt) {
                    if (toggleMode) {
                        android.app.Activity act = activityOf(wv.getContext());
                        if ((k == KeyEvent.KEYCODE_MENU) && act != null) {
                            wv.clearFocus();
                            ClaudeHand.hide();
                            if (isYt || u.contains("youtube.com") || u.contains("youtu.be")) {
                                ClaudeSet.section = "YT";
                            }
                            ClaudeSet.show(act);
                        } else {
                            wv.evaluateJavascript("window.__stvToggleMode&&window.__stvToggleMode()", null);
                        }
                    } else if (media) {
                        if (k == KeyEvent.KEYCODE_MEDIA_NEXT || k == KeyEvent.KEYCODE_CHANNEL_UP) {
                            wv.evaluateJavascript("(function(){var b=document.querySelector('ytmusic-player-bar .next-button,tp-yt-paper-icon-button.next-button,.ytp-next-button,[aria-label*=\"Next\" i],[title*=\"Next\" i],[data-testid*=\"next\" i]');if(b)b.click();})()", null);
                        } else if (k == KeyEvent.KEYCODE_MEDIA_PREVIOUS || k == KeyEvent.KEYCODE_CHANNEL_DOWN) {
                            wv.evaluateJavascript("(function(){var b=document.querySelector('ytmusic-player-bar .previous-button,tp-yt-paper-icon-button.previous-button,.ytp-prev-button,[aria-label*=\"Prev\" i],[title*=\"Prev\" i],[data-testid*=\"prev\" i]');if(b)b.click();})()", null);
                        } else if (k == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || k == KeyEvent.KEYCODE_MEDIA_REWIND) {
                            int d = k == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD ? 10 : -10;
                            wv.evaluateJavascript("(function(){var v=document.querySelector('video,audio');if(v&&isFinite(v.currentTime))v.currentTime=Math.max(0,v.currentTime+" + d + ");})()", null);
                        } else {
                            String act = k == KeyEvent.KEYCODE_MEDIA_PLAY ? "v.play()" : k == KeyEvent.KEYCODE_MEDIA_PAUSE ? "v.pause()" : "if(v.paused)v.play();else v.pause()";
                            wv.evaluateJavascript("(function(){var v=document.querySelector('video,audio');if(v){" + act + ";}})()", null);
                        }
                    } else if (ok) {
                        final WebView fwv = wv;
                        wv.evaluateJavascript("(function(){if(document.body)document.body.classList.remove('stv-touch');return window.__stvGenOk&&window.__stvGenOk();})()", new android.webkit.ValueCallback<String>() {
                            @Override public void onReceiveValue(String r) {
                                if (r == null) return;
                                if (r.contains("kbd")) showKeyboard(fwv);
                                else if (r.contains("mic")) listen(fwv);
                            }
                        });
                    } else {
                        wv.evaluateJavascript("if(document.body)document.body.classList.remove('stv-touch');window.__stvGenNav&&window.__stvGenNav('" + dir + "')", null);
                    }
                    return true;
                }
                wv.evaluateJavascript(JS, null);
                if (media) {
                    wv.evaluateJavascript("(function(){var v=document.querySelector('video');if(v){var p=document.getElementById('movie_player')||document.querySelector('.html5-video-player');if(v.paused){if(p&&typeof p.playVideo==='function')try{p.playVideo();}catch(e){}else try{v.play();}catch(e){}}else{if(p&&typeof p.pauseVideo==='function')try{p.pauseVideo();}catch(e){}else try{v.pause();}catch(e){}}}})()", null);
                } else {
                    wv.evaluateJavascript(ok ? "window.__stvOk&&window.__stvOk()" : "window.__stvNav&&window.__stvNav('" + dir + "')", null);
                }
            } catch (Throwable ignore) {}
        }
        return true;
    }
}
