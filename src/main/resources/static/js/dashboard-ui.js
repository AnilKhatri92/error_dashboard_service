const API='/api/logs',PAGE_SIZE=20,MAX_BYTES=500*1024*1024;
const state={page:0,search:'',sortBy:'uploadedAt',xhr:null,deleteId:null,errorFileId:null,files:[],visibleLines:[],errorOffset:0,errorTotal:0,errorLimit:10,errorRequest:0};
const $=s=>document.querySelector(s), rows=$('#file-rows');
function escapeHtml(value){return String(value??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))}
function bytes(value){if(value<1024)return `${value} B`;if(value<1024**2)return `${(value/1024).toFixed(1)} KB`;if(value<1024**3)return `${(value/1024**2).toFixed(1)} MB`;return `${(value/1024**3).toFixed(2)} GB`}
function date(value){return value?new Intl.DateTimeFormat(undefined,{dateStyle:'medium',timeStyle:'short'}).format(new Date(value)):'—'}
function csrfToken(){return document.cookie.split('; ').find(value=>value.startsWith('XSRF-TOKEN='))?.split('=').slice(1).join('=')}
async function api(url,options={}){const request={...options,headers:{...(options.headers||{})}};if(request.method&&request.method!=='GET'){const token=csrfToken();if(token)request.headers['X-XSRF-TOKEN']=decodeURIComponent(token)}const response=await fetch(url,request);if(!response.ok){let body;try{body=await response.json()}catch{}throw new Error(body?.detail||`Request failed (${response.status})`)}return response.status===204?null:response.json()}
function notify(message){const node=$('#notice');node.textContent=message;node.classList.add('show');clearTimeout(notify.timer);$('#notification-message').textContent=message;notify.timer=setTimeout(()=>node.classList.remove('show'),3800)}
async function loadSummary(){const s=await api(`${API}/summary`);$('#total-files').textContent=Number(s.totalFiles).toLocaleString();$('#storage-used').innerHTML=bytes(s.totalStorageBytes);$('#max-file-size').textContent=bytes(s.quotaBytes);$('#total-errors').textContent=Number(s.totalErrorLines).toLocaleString()}
async function loadFiles(){const params=new URLSearchParams({page:state.page,size:PAGE_SIZE,sortBy:state.sortBy,direction:state.sortBy==='name'?'asc':'desc'});if(state.search)params.set('search',state.search);try{const data=await api(`${API}?${params}`);renderRows(data.content||[]);const pages=data.totalPages||0;$('#page-info').textContent=pages?`Page ${state.page+1} of ${pages} · ${data.totalElements} files`:'No files';$('#previous').disabled=state.page<=0;$('#next').disabled=state.page+1>=pages}catch(error){rows.innerHTML=`<div class="empty">${escapeHtml(error.message)}</div>`;notify(error.message)}}
function renderRows(files){state.files=files;if(!files.length){state.errorRequest++;renderSeverity(null);rows.innerHTML='<div class="empty"><strong>No log files yet</strong>Upload a log to start finding patterns.</div>';state.errorFileId=null;$('#file-details').innerHTML='<div class="detail-placeholder"><strong>No files to display</strong>Upload a log file to see its details here.</div>';return}rows.innerHTML=files.map(file=>`<button class="sidebar-file ${String(file.id)===String(state.errorFileId)?'active':''}" data-view="${escapeHtml(file.id)}" type="button"><span class="file-icon">LOG</span><span class="sidebar-file-info"><span class="sidebar-file-name" title="${escapeHtml(file.originalFilename)}">${escapeHtml(file.originalFilename)}</span><span class="sidebar-file-meta">${bytes(file.sizeBytes)} · ${Number(file.errorCount).toLocaleString()} errors</span></span></button>`).join('');let selected=files.find(file=>String(file.id)===String(state.errorFileId));if(!selected)selected=files[0];if(String(selected.id)!==String(state.errorFileId)){state.errorFileId=selected.id;state.errorOffset=0;renderSelectedFile(selected,true)}else{renderSelectedFile(selected,false)}}
function renderSelectedFile(file,reset){renderSeverity(file);rows.querySelectorAll('.sidebar-file').forEach(button=>button.classList.toggle('active',String(button.dataset.view)===String(file.id)));$('#file-details').innerHTML=`<header class="detail-top"><div><h2>${escapeHtml(file.originalFilename)}</h2><p>Uploaded ${date(file.uploadedAt)} · <span class="badge ${file.status==='PROCESSING'?'processing':''}">${escapeHtml(file.status.toLowerCase())}</span></p></div><button class="text-btn delete" data-delete="${escapeHtml(file.id)}" data-name="${escapeHtml(file.originalFilename)}">Delete file</button></header><div class="detail-stats"><div class="detail-stat"><strong>File size</strong><span>${bytes(file.sizeBytes)}</span></div><div class="detail-stat"><strong>Error lines</strong><span>${Number(file.errorCount).toLocaleString()}</span></div><div class="detail-stat"><strong>Warnings</strong><span>${Number(file.warnCount).toLocaleString()}</span></div><div class="detail-stat"><strong>SHA-256</strong><span title="${escapeHtml(file.sha256||'')}">${escapeHtml((file.sha256||'—').slice(0,16))}${file.sha256?'…':''}</span></div></div><div class="log-toolbar"><h3>Log entries</h3><div class="log-filters"><label class="visually-hidden" for="error-query">Search log messages</label><input id="error-query" type="search" placeholder="Search log messages"><label class="visually-hidden" for="error-level">Filter by log level</label><select id="error-level" aria-label="Filter by log level"><option>ERROR</option><option>WARN</option><option>FATAL</option><option>EXCEPTION</option><option>INFO</option><option>DEBUG</option><option>TRACE</option><option value="">All levels</option></select><button class="text-btn" id="search-errors" type="button">Apply</button></div></div><div class="log-table-wrap"><table class="log-table"><thead><tr><th>Timestamp</th><th>Level</th><th scope="col">Source</th><th scope="col">Function</th><th scope="col">Log message</th><th><span class="visually-hidden">Details</span></th></tr></thead><tbody id="error-lines"><tr><td colspan="6" class="log-empty">Loading log entries…</td></tr></tbody></table></div><div class="pagination"><span id="error-page-info"></span><div><label for="error-page-size">Rows</label><select class="page-size" id="error-page-size" aria-label="Rows per page"><option value="10" selected>10</option><option value="20">20</option><option value="50">50</option><option value="100">100</option><option value="ALL">ALL</option></select><button id="errors-previous" type="button">Previous</button> <button id="errors-next" type="button">Next</button></div></div>`;if(reset){$('#error-query').value='';$('#error-level').value='ERROR';state.errorLimit=10}loadErrors()}
async function refresh(){try{await Promise.all([loadSummary(),loadFiles(),loadActivity()])}catch(error){notify(error.message)}}
function startUpload(file){if(!file)return;if(file.size===0){notify('This file is empty. Choose a non-empty log.');return}if(file.size>MAX_BYTES){notify('This file exceeds the 500 MB limit.');return}const ext=file.name.split('.').pop().toLowerCase();if(!['log','txt','json','gz'].includes(ext)){notify('Choose a .log, .txt, .json, or .gz file.');return}const form=new FormData();form.append('file',file);const xhr=new XMLHttpRequest();state.xhr=xhr;$('#upload-state').classList.add('show');$('#upload-label').textContent=`Uploading ${file.name} · 0%`;$(`#progress-fill`).style.width='0%';xhr.open('POST',`${API}/upload`);const token=csrfToken();if(token)xhr.setRequestHeader('X-XSRF-TOKEN',decodeURIComponent(token));xhr.upload.onprogress=e=>{if(e.lengthComputable){const pct=Math.round(e.loaded/e.total*100);$('#progress-fill').style.width=`${pct}%`;$('#upload-label').textContent=`Uploading ${file.name} · ${pct}%`}};xhr.onload=()=>{state.xhr=null;$('#upload-state').classList.remove('show');if(xhr.status>=200&&xhr.status<300){notify('Log uploaded and indexed.');state.page=0;refresh()}else{let message=`Upload failed (${xhr.status})`;try{message=JSON.parse(xhr.responseText).detail||message}catch{}notify(message)}};xhr.onerror=()=>{state.xhr=null;$('#upload-state').classList.remove('show');notify('Network error while uploading. Try again.')};xhr.onabort=()=>{state.xhr=null;$('#upload-state').classList.remove('show');notify('Upload cancelled.')};xhr.send(form)}
function sourceLocation(line){const match=line.match(/\bat\s+([\w$.-]+(?:\.[\w$-]+)*)\.([\w$<>.-]+)\(([^():]+):(\d+)\)/);if(!match)return{source:'—',method:'—'};return{source:`${match[3]}:${match[4]}`,method:`${match[2]}()`}}
function logRow(line,index){const timestampMatch=line.match(/\b\d{4}-\d{2}-\d{2}[T ][\d:.+-]+Z?\b|\b\w{3}\s+\d{1,2}[, ]+\d{4}[ T]+\d{1,2}:\d{2}:\d{2}(?:\.\d+)?\b/);const levelMatch=line.match(/\b(ERROR|WARN(?:ING)?|FATAL|EXCEPTION|INFO|DEBUG|TRACE)\b/i);const level=(levelMatch?.[1]||'LOG').toUpperCase();const location=sourceLocation(line);const preview=line.length>300?`${line.slice(0,300)}…`:line;return `<tr><td>${escapeHtml(timestampMatch?.[0]||'—')}</td><td><span class="log-level ${level==='WARN'||level==='WARNING'?'warn':level==='ERROR'||level==='FATAL'||level==='EXCEPTION'?'':'other'}">${escapeHtml(level)}</span></td><td class="log-source">${escapeHtml(location.source)}</td><td class="log-source">${escapeHtml(location.method)}</td><td><div class="log-message log-preview">${escapeHtml(preview)}</div></td><td><button class="icon-btn" data-log-detail="${index}" type="button" aria-label="View complete log entry" title="View complete log entry"><svg viewBox="0 0 24 24" fill="none" aria-hidden="true"><path d="M2.5 12s3.4-6 9.5-6 9.5 6-9.5 6-9.5-6-9.5-6Z" stroke="currentColor" stroke-width="1.8"/><circle cx="12" cy="12" r="2.7" stroke="currentColor" stroke-width="1.8"/></svg></button></td></tr>`}
async function loadErrors(){
  if(!state.errorFileId)return;
  const request=++state.errorRequest,apply=$('#search-errors'),tbody=$('#error-lines'),all=state.errorLimit==='ALL',limit=all?500:state.errorLimit;
  if(apply){apply.disabled=true;apply.innerHTML='<span class="spinner" aria-hidden="true"></span>Applying'}
  if(tbody)tbody.innerHTML='<tr><td colspan="6" class="log-loading"><span class="spinner" aria-hidden="true"></span>Loading log entries…</td></tr>';
  $('#errors-previous').disabled=true;$('#errors-next').disabled=true;
  const query=$('#error-query')?.value,level=$('#error-level')?.value;
  const fetchPage=offset=>{const params=new URLSearchParams({limit,offset});if(query)params.set('q',query);if(level)params.set('level',level);return api(`${API}/${state.errorFileId}/errors?${params}`)};
  try{
    const result=await fetchPage(state.errorOffset);
    if(request!==state.errorRequest)return;
    let lines=result.lines;
    if(all){
      lines=[...result.lines];
      for(let offset=limit;offset<result.totalMatches;offset+=limit){
        const next=await fetchPage(offset);
        if(request!==state.errorRequest)return;
        lines.push(...next.lines);
      }
    }
    state.visibleLines=lines;state.errorTotal=result.totalMatches;
    $('#error-lines').innerHTML=lines.length?lines.map(logRow).join(''):'<tr><td colspan="6" class="log-empty">No matching lines in this file.</td></tr>';
    const pages=Math.ceil(result.totalMatches/limit),page=Math.floor(state.errorOffset/limit)+1;
    $('#error-page-info').textContent=all?`Showing all ${result.totalMatches.toLocaleString()} matches`:`Page ${page} of ${Math.max(pages,1)} · ${result.totalMatches.toLocaleString()} matches`;
    $('#errors-previous').disabled=all||state.errorOffset===0;
    $('#errors-next').disabled=all||state.errorOffset+limit>=result.totalMatches;
  }catch(error){
    if(request!==state.errorRequest)return;
    $('#error-lines').innerHTML=`<tr><td colspan="6" class="log-empty">${escapeHtml(error.message)}</td></tr>`;
  }finally{if(request===state.errorRequest&&apply){apply.disabled=false;apply.textContent='Apply'}}
}
document.addEventListener('click',async event=>{const view=event.target.closest('[data-view]'),del=event.target.closest('[data-delete]'),close=event.target.closest('[data-close]'),logDetail=event.target.closest('[data-log-detail]');if(view){const file=state.files.find(item=>String(item.id)===String(view.dataset.view));if(file){state.errorFileId=file.id;state.errorOffset=0;renderSelectedFile(file,true)}}if(del){state.deleteId=del.dataset.delete;$('#delete-copy').textContent=`“${del.dataset.name}” and its metadata will be permanently removed.`;$('#delete-modal').classList.add('open')}if(close)$('#'+close.dataset.close).classList.remove('open');if(logDetail){const line=state.visibleLines[Number(logDetail.dataset.logDetail)];if(line!==undefined){$('#full-log-message').textContent=line;$('#log-detail-modal').classList.add('open')}}if(event.target.closest('#search-errors')){state.errorOffset=0;loadErrors()}if(state.errorLimit!=='ALL'&&event.target.closest('#errors-previous')){state.errorOffset=Math.max(0,state.errorOffset-state.errorLimit);loadErrors()}if(state.errorLimit!=='ALL'&&event.target.closest('#errors-next')){state.errorOffset+=state.errorLimit;loadErrors()}});
$('#confirm-delete').addEventListener('click',async()=>{if(!state.deleteId)return;try{await api(`${API}/${state.deleteId}`,{method:'DELETE'});$('#delete-modal').classList.remove('open');notify('Log file deleted.');refresh()}catch(error){notify(error.message)}});
$('#choose-file').addEventListener('click',()=>$('#file-input').click());$('#file-input').addEventListener('change',e=>{startUpload(e.target.files[0]);e.target.value=''});$('#cancel-upload').addEventListener('click',()=>state.xhr?.abort());
const drop=$('#drop-zone');drop.addEventListener('dragover',e=>{e.preventDefault();drop.classList.add('drag')});drop.addEventListener('dragleave',()=>drop.classList.remove('drag'));drop.addEventListener('drop',e=>{e.preventDefault();drop.classList.remove('drag');startUpload(e.dataTransfer.files[0])});
$('#refresh').addEventListener('click',refresh);$('#previous').addEventListener('click',()=>{state.page--;loadFiles()});$('#next').addEventListener('click',()=>{state.page++;loadFiles()});$('#sort').addEventListener('change',e=>{state.sortBy=e.target.value;state.page=0;loadFiles()});let searchTimer;$('#search').addEventListener('input',e=>{clearTimeout(searchTimer);searchTimer=setTimeout(()=>{state.search=e.target.value.trim();state.page=0;loadFiles()},250)});
document.addEventListener('change',event=>{if(event.target.id==='error-level'){state.errorOffset=0;loadErrors()}if(event.target.id==='error-page-size'){state.errorLimit=event.target.value==='ALL'?event.target.value:Number(event.target.value);state.errorOffset=0;loadErrors()}});
document.querySelectorAll('.modal-backdrop').forEach(modal=>modal.addEventListener('click',e=>{if(e.target===modal)modal.classList.remove('open')}));document.addEventListener('keydown',e=>{if(e.key==='Escape')document.querySelectorAll('.modal-backdrop.open').forEach(m=>m.classList.remove('open'))});
const navigation = $('#dashboard-nav');
const menu = $('#nav-toggle');
const mobile = matchMedia('(max-width: 850px)');
function showNavigation(open) {
  navigation.hidden = !open;
  menu.setAttribute('aria-expanded', String(open));
}
showNavigation(!mobile.matches);
mobile.addEventListener('change', () => showNavigation(!mobile.matches));
menu.addEventListener('click', () => showNavigation(navigation.hidden));
navigation.addEventListener('click', event => {
  const link = event.target.closest('a');
  if (!link) return;
  navigation.querySelector('[aria-current]')?.removeAttribute('aria-current');
  link.setAttribute('aria-current', 'location');
  if (mobile.matches) {
    showNavigation(false);
    document.getElementById(link.hash.slice(1))?.focus();
  }
});

const themeButton = $('#theme-toggle');
const systemTheme = matchMedia('(prefers-color-scheme: dark)');
let preferredTheme;
try { preferredTheme = localStorage.getItem('logroom-theme'); } catch {}
function setTheme(theme) {
  document.body.dataset.theme = theme;
  themeButton.setAttribute('aria-pressed', String(theme === 'dark'));
}
setTheme(preferredTheme || (systemTheme.matches ? 'dark' : 'light'));
themeButton.addEventListener('click', () => {
  preferredTheme = document.body.dataset.theme === 'dark' ? 'light' : 'dark';
  setTheme(preferredTheme);
  try { localStorage.setItem('logroom-theme', preferredTheme); } catch {}
});
systemTheme.addEventListener('change', () => {
  if (!preferredTheme) setTheme(systemTheme.matches ? 'dark' : 'light');
});

function renderSeverity(file) {
  const chart = $('#severity-chart');
  if (!file) {
    chart.textContent = 'Select a stored log to view counts.';
    return;
  }
  const errors = Number(file.errorCount), warnings = Number(file.warnCount);
  const max = Math.max(1, errors, warnings);
  chart.innerHTML = [
    ['Errors', errors, 'errors'],
    ['Warnings', warnings, 'warnings']
  ].map(([label, value, type]) =>
    `<label class="severity-row"><span>${label}</span><meter class="${type}" min="0" max="${max}" value="${value}"></meter><strong>${value.toLocaleString()}</strong></label>`
  ).join('');
}

let recentUploads = [];
let activityRequest = 0;
function renderActivity() {
  const days = Number($('#activity-period').value);
  const cutoff = Date.now() - days * 86400000;
  const files = recentUploads.filter(file => !days || Date.parse(file.uploadedAt) >= cutoff);
  $('#activity-list').innerHTML = files.length ? files.map(file =>
    `<li><strong>${escapeHtml(file.originalFilename)}</strong><time datetime="${escapeHtml(file.uploadedAt)}">${escapeHtml(date(file.uploadedAt))}</time></li>`
  ).join('') : '<li>No uploads in this period.</li>';
}
async function loadActivity() {
  const request = ++activityRequest;
  try {
    const data = await api(`${API}?page=0&size=20&sortBy=uploadedAt&direction=desc`);
    if (request !== activityRequest) return;
    recentUploads = data.content || [];
    renderActivity();
  } catch {
    if (request === activityRequest) {
      recentUploads = [];
      $('#activity-list').textContent = 'Recent uploads could not be loaded.';
    }
  }
}
$('#activity-period').addEventListener('change', renderActivity);

const dashboardShell = $('.shell');
document.querySelectorAll('.modal-backdrop').forEach(dialog => {
  let opener;
  new MutationObserver(() => {
    const open = dialog.classList.contains('open');
    dashboardShell.inert = open;
    if (open) {
      opener = document.activeElement;
      dialog.querySelector('button').focus();
    } else if (opener?.isConnected) {
      opener.focus();
    } else {
      $('#file-details').focus();
    }
  }).observe(dialog, { attributes: true, attributeFilter: ['class'] });
  dialog.addEventListener('keydown', event => {
    if (event.key !== 'Tab') return;
    const controls = dialog.querySelectorAll('button:not(:disabled)');
    const first = controls[0];
    const last = controls[controls.length - 1];
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first.focus();
    }
  });
});
refresh();
