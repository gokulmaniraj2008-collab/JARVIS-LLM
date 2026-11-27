const $=s=>document.querySelector(s);
const messages=$("#messages"),settingsDialog=$("#settingsDialog"),historyDialog=$("#historyDialog"),memoryDialog=$("#memoryDialog");
const DEFAULT_API_BASE="https://jarvis-llm-gokulmaniraj2008-collabs-projects.vercel.app/api";
let settings={url:localStorage.getItem("jarvis_api_url")||DEFAULT_API_BASE,token:localStorage.getItem("jarvis_api_token")||""};
let conversationId=localStorage.getItem("jarvis_conversation_id")||"";
$("#apiUrl").value=settings.url;$("#apiToken").value=settings.token;
const language=$("#languageSelect");language.value=localStorage.getItem("jarvis_language")||"en";
language.addEventListener("change",()=>localStorage.setItem("jarvis_language",language.value));
function addBubble(text,who="assistant",provider=""){const el=document.createElement("article");el.className="bubble "+who;const meta=document.createElement("div");meta.className="meta";meta.textContent=who==="user"?"YOU":("JARVIS"+(provider?" · "+provider.toUpperCase():""));const body=document.createElement("div");body.textContent=text;el.append(meta,body);messages.append(el);el.scrollIntoView({behavior:"smooth",block:"end"});return el}
function apiUrl(path){return settings.url.replace(/\/$/,"")+path}
async function api(path,body=null,method="POST",auth=true){const headers={"Content-Type":"application/json"};if(auth&&settings.token)headers.Authorization="Bearer "+settings.token;const response=await fetch(apiUrl(path),{method,headers,body:body?JSON.stringify(body):undefined});let data={};try{data=await response.json()}catch{}if(!response.ok){const error=new Error(data.detail||("API returned "+response.status));error.status=response.status;throw error}return data}
async function checkConnection(){const badge=$("#connection");try{const h=await api("/health",null,"GET",false);const ai=Object.entries(h.ai_providers||{}).filter(([,v])=>v).map(([k])=>k);badge.textContent=h.database_configured&&h.api_token_configured?(ai.length?"SYSTEM ONLINE":"AI KEY NEEDED"):"SETUP INCOMPLETE";badge.dataset.state=h.database_configured&&h.api_token_configured?"ready":"pending";return h}catch(e){badge.textContent=(e.status===401||e.status===403)?"ACCESS BLOCKED":"API OFFLINE";badge.dataset.state="offline";badge.title=(e.status===401||e.status===403)?"The API is reachable but access is blocked by server authentication.":"The API endpoint could not be reached.";return null}}
function newConversation(){conversationId="";localStorage.removeItem("jarvis_conversation_id");messages.replaceChildren();$("#welcome").hidden=false;$("#message").value="";$("#message").focus();historyDialog?.close();document.querySelectorAll(".nav-item").forEach(x=>x.classList.remove("active"));$("#homeNav")?.classList.add("active")}
async function send(text){text=(text||"").trim();if(!text)return;$("#welcome").hidden=true;addBubble(text,"user");$("#message").value="";const wait=addBubble("Thinking…");$("#sendBtn").disabled=true;try{if(text.startsWith("/calc ")){const exp=text.slice(6);if(!/^[0-9+*/().%\s-]+$/.test(exp))throw Error("Only basic arithmetic is allowed.");const value=Function('"use strict";return ('+exp+')')();if(!Number.isFinite(value))throw Error("Invalid calculation.");wait.lastChild.textContent=String(value);return}const result=await api("/chat",{message:text,conversation_id:conversationId||null,language:language.value});conversationId=result.conversation_id||conversationId;if(conversationId)localStorage.setItem("jarvis_conversation_id",conversationId);wait.lastChild.textContent=result.response||"No response received.";wait.querySelector(".meta").textContent="JARVIS · "+(result.provider||"AI").toUpperCase();speak(wait.lastChild.textContent)}catch(e){wait.lastChild.textContent="I couldn't reach your AI service: "+e.message+"\nOpen Settings to verify the API endpoint and access token; if the endpoint shows a hosting login page, its deployment access settings must be corrected by the project owner."}finally{$("#sendBtn").disabled=false}}
$("#sendBtn").onclick=()=>send($("#message").value);
$("#message").addEventListener("keydown",e=>{if(e.key==="Enter"&&!e.shiftKey){e.preventDefault();send(e.target.value)}});
document.querySelectorAll("[data-prompt]").forEach(b=>b.onclick=()=>{if(b.dataset.prompt.endsWith(": ")){const input=$("#message");input.value=b.dataset.prompt;input.focus();input.setSelectionRange(input.value.length,input.value.length)}else send(b.dataset.prompt)});
function speak(text){if("speechSynthesis"in window){speechSynthesis.cancel();const u=new SpeechSynthesisUtterance(text);u.lang=language.value==="ta"?"ta-IN":"en-IN";speechSynthesis.speak(u)}}
function openSettings(){settingsDialog.showModal()}
$("#settingsBtn").onclick=openSettings;document.querySelector('[data-action="settings"]').onclick=openSettings;
$("#saveSettings").onclick=()=>{settings={url:$("#apiUrl").value.trim().replace(/\/$/,""),token:$("#apiToken").value.trim()};localStorage.setItem("jarvis_api_url",settings.url);localStorage.setItem("jarvis_api_token",settings.token);checkConnection()};
$("#newChatBtn").onclick=newConversation;$("#mobileNewChatBtn").onclick=newConversation;$("#homeNav").onclick=newConversation;
function openMemory(){memoryDialog.showModal();$("#memoryNote").focus()}document.querySelectorAll('[data-action="memory"]').forEach(b=>b.onclick=openMemory);$("#mobileMemoryBtn").onclick=openMemory;
$("#saveMemoryBtn").onclick=async()=>{const note=$("#memoryNote").value.trim();if(!note){$("#memoryResult").style.display="block";$("#memoryResult").textContent="Write a note before saving.";return}try{const r=await api("/memory",{note});$("#memoryResult").style.display="block";$("#memoryResult").textContent=r.result;$("#memoryNote").value=""}catch(e){$("#memoryResult").style.display="block";$("#memoryResult").textContent="Couldn't save memory: "+e.message}};
$("#viewMemoryBtn").onclick=async()=>{const result=$("#memoryResult");result.style.display="block";result.textContent="Loading your saved memories…";try{const r=await api("/memory",null,"GET");result.textContent=r.memories||"No saved memories yet."}catch(e){result.textContent="Couldn't load memories: "+e.message}};
document.querySelector('[data-action="calculate"]').onclick=()=>{const input=$("#message");input.value="/calc ";input.focus();input.setSelectionRange(input.value.length,input.value.length)};
document.querySelector('[data-action="search"]').onclick=()=>{const input=$("#message");input.value="Help me research: ";input.focus();input.setSelectionRange(input.value.length,input.value.length)};
async function showHistory(){const list=$("#historyList");list.replaceChildren();const loading=document.createElement("div");loading.className="history-empty";loading.textContent="Loading conversations…";list.append(loading);historyDialog.showModal();try{const r=await api("/history",null,"GET");list.replaceChildren();if(!r.conversations?.length){loading.textContent="No conversations saved yet.";list.append(loading);return}r.conversations.forEach(c=>{const button=document.createElement("button");button.className="history-entry";const title=document.createElement("strong");title.textContent=c.title||"Untitled conversation";const date=document.createElement("small");date.textContent=new Date(c.updated_at).toLocaleString();button.append(title,date);button.onclick=()=>loadConversation(c.id);list.append(button)})}catch(e){loading.textContent="History unavailable: "+e.message}}
async function loadConversation(id){try{const r=await api("/history?conversation_id="+encodeURIComponent(id),null,"GET");conversationId=id;localStorage.setItem("jarvis_conversation_id",id);messages.replaceChildren();$("#welcome").hidden=true;r.messages.forEach(m=>addBubble(m.content,m.role,m.provider||""));historyDialog.close()}catch(e){const list=$("#historyList");list.textContent="Couldn't open conversation: "+e.message}}
$("#historyBtn").onclick=showHistory;$("#mobileHistoryBtn").onclick=showHistory;$("#closeHistory").onclick=()=>historyDialog.close();
$("#voiceBtn").onclick=()=>{const SR=window.SpeechRecognition||window.webkitSpeechRecognition;if(!SR){$("#voiceLabel").textContent="VOICE INPUT NOT SUPPORTED";return}const rec=new SR();rec.lang=language.value==="ta"?"ta-IN":"en-IN";rec.interimResults=false;$("#voiceLabel").textContent="LISTENING…";rec.onresult=e=>{const t=e.results[0][0].transcript;$("#message").value=t;send(t)};rec.onerror=()=>$("#voiceLabel").textContent="VOICE INPUT ERROR";rec.onend=()=>$("#voiceLabel").textContent="VOICE INPUT";rec.start()};
document.addEventListener("keydown",e=>{if((e.metaKey||e.ctrlKey)&&e.key.toLowerCase()==="k"){e.preventDefault();newConversation()}});
if("serviceWorker"in navigator)window.addEventListener("load",()=>navigator.serviceWorker.register("./sw.js").catch(()=>{}));

const menuDialog=$("#menuDialog"),infoDialog=$("#infoDialog");
function closeMenu(){menuDialog.close()}
function menuInfo(title,text){closeMenu();$("#infoTitle").textContent=title;$("#infoText").textContent=text;infoDialog.showModal()}
$("#menuBtn").onclick=()=>menuDialog.showModal();
$("#closeMenu").onclick=closeMenu;
$("#closeInfo").onclick=()=>infoDialog.close();
$("#menuNewChat").onclick=()=>{closeMenu();newConversation()};
$("#menuSearch").onclick=()=>{closeMenu();const input=$("#message");input.value="Help me research: ";input.focus();input.setSelectionRange(input.value.length,input.value.length)};
$("#menuCalculate").onclick=()=>{closeMenu();const input=$("#message");input.value="/calc ";input.focus();input.setSelectionRange(input.value.length,input.value.length)};
$("#menuHistory").onclick=()=>{closeMenu();showHistory()};
$("#menuMemory").onclick=()=>{closeMenu();openMemory()};
$("#menuSettings").onclick=()=>{closeMenu();openSettings()};
$("#menuLibrary").onclick=()=>menuInfo("Library","A personal file library is planned. It is not connected yet, so this option does not pretend to open files.");
$("#menuModel").onclick=()=>{closeMenu();window.open("https://github.com/gokulmaniraj2008-collab/JARVIS-LLM","_blank","noopener")};
$("#menuTraining").onclick=()=>menuInfo("Training progress","Training dashboard is planned. Follow dataset preparation and model training in the JARVIS-LLM GitHub repository.");
$("#menuAppearance").onclick=()=>menuInfo("Appearance","The current workspace uses the dark theme. Additional appearance options are not implemented yet.");
$("#menuHelp").onclick=()=>menuInfo("Help & feedback","For help, open the JARVIS-LLM GitHub repository and create an issue describing the problem.");

checkConnection();
