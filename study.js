'use strict';
const $ = s => document.querySelector(s);
const $$ = s => [...document.querySelectorAll(s)];
const key = 'nova-secondary-foundation-v1';
let data = { grade: '1', system: 'general', tasks: [], completed: [] };
try { const saved = JSON.parse(localStorage.getItem(key)); if (saved && Array.isArray(saved.tasks)) data = { ...data, ...saved }; } catch (_) {}
const names = { '1':'الأول الثانوي', '2':'الثاني الثانوي', '3':'الثالث الثانوي' };
if (!names[data.grade]) data.grade = '1';
if (!EDUCATION[data.system]) data.system = 'general';
if (!Array.isArray(data.completed)) data.completed=[];
if (!Array.isArray(data.curriculumPlan)) data.curriculumPlan=[];
function save(){ try { localStorage.setItem(key, JSON.stringify(data)); } catch (_) {} }
function localDate(){ const d = new Date(); return [d.getFullYear(), String(d.getMonth()+1).padStart(2,'0'), String(d.getDate()).padStart(2,'0')].join('-'); }
const AR_DIGITS='٠١٢٣٤٥٦٧٨٩';
function ar(n){ return String(n).replace(/[0-9]/g, d => AR_DIGITS[+d]); }
function arDigits(s){ return String(s).replace(/[0-9]/g, d => AR_DIGITS[+d]).replace(/٪/g,'٪'); }
const SUBJECT_VISUAL = {
 'الرياضيات':'▦','الرياضيات البحتة':'▦','الرياضيات التطبيقية':'▦','الإحصاء':'▦',
 'الفيزياء':'⚛','الكيمياء':'⚗','الأحياء':'❁','العلوم المتكاملة':'❁','العلوم':'❁',
 'اللغة العربية':'✒','النحو':'✒','الصرف':'✒','البلاغة':'✒','الأدب والنصوص':'✒','المطالعة والإنشاء':'✒',
 'اللغة الأجنبية الأولى':'🌐','اللغة الأجنبية الثانية':'🌐',
 'التاريخ':'◷','الجغرافيا':'◎','الفلسفة والمنطق':'◇','الفلسفة':'◇','المنطق':'◇','علم النفس':'◍',
 'القرآن الكريم':'۩','التفسير':'۩','الحديث':'۩','التوحيد':'☾','الفقه':'☾',
 'التربية الدينية':'☾','التربية الوطنية':'★','التربية الرياضية':'⚽','الحاسب الآلي':'⌘','البرمجة والذكاء الاصطناعي':'⌘'
};
function subjectEmoji(name){ return SUBJECT_VISUAL[name] || '✦'; }
function escapeText(s){ return String(s).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c])); }
function updateGrade(){ $('#grade').value = data.grade; $('#education-system').value=data.system; $$('.grade-name').forEach(el => el.textContent = names[data.grade]+' · '+EDUCATION[data.system].name); }
function changeProfile(){data.branch='';save();updateGrade();renderCatalog();renderLessons();renderQuizList();}
$('#grade').addEventListener('change', e => { data.grade=e.target.value; changeProfile(); });
$('#education-system').addEventListener('change', e => {data.system=e.target.value;changeProfile();});
function showPage(){ const id = location.hash.slice(1) || 'home'; const page = document.getElementById(id); const actual = page && page.classList.contains('page') ? id : 'home'; $$('.page').forEach(el => el.classList.toggle('hidden', el.id !== actual)); $$('.nav a').forEach(el => el.classList.toggle('active', el.dataset.page === actual)); window.scrollTo(0,0); }
window.addEventListener('hashchange',showPage);
function taskMarkup(tasks){ if (!tasks.length) return '<div class="empty"><span>✧</span>مفيش مهام هنا لسه.<br>ابدأ بإضافة أول مهمة ليك.</div>'; return tasks.map(t => `<div class="task ${t.done?'done':''}"><input type="checkbox" data-check="${escapeText(t.id)}" aria-label="تحديد المهمة كمكتملة" ${t.done?'checked':''}><label><b>${escapeText(t.title)}</b><small>${escapeText(t.date)}</small></label><button type="button" data-delete="${escapeText(t.id)}" aria-label="حذف المهمة">×</button></div>`).join(''); }
function renderTasks(){
 const today=data.tasks.filter(t=>t.date===localDate());
 const done=today.filter(t=>t.done).length;
 $('#home-tasks').innerHTML=taskMarkup(today);
 $('#all-tasks').innerHTML=taskMarkup([...data.tasks].sort( (a,b)=>a.date.localeCompare(b.date)));
 $('#task-count').textContent=ar(today.length)+' مهمة';
 $('#done-count').textContent=ar(done)+' مهمة';
 const pct=today.length?Math.round(done/today.length*100):0;
 const dayBar=$('#day-bar'), dayPct=$('#day-percent');
 if(dayBar){ dayBar.style.width=pct+'%'; }
 if(dayPct){ dayPct.textContent=ar(pct)+'٪'; }
 const allCount=$('#all-count');
 if(allCount){ allCount.textContent=data.tasks.length?ar(data.tasks.length)+' مهمة':'لسه فاضية'; }
}
$('#task-form').addEventListener('submit', e => { e.preventDefault(); const title=$('#task-title').value.trim(); const date=$('#task-date').value; if(!title || !date) return; data.tasks.push({id:Date.now().toString(36)+Math.random().toString(36).slice(2),title,date,done:false}); save(); renderTasks(); $('#task-title').value=''; renderTasks(); });
document.addEventListener('change',e=>{ if(e.target.dataset.check){ const task=data.tasks.find(t=>t.id===e.target.dataset.check); if(task){task.done=e.target.checked;save();renderTasks();} } });
document.addEventListener('click',e=>{ const id=e.target.dataset.delete; if(id){ data.tasks=data.tasks.filter(t=>t.id!==id);save();renderTasks(); } });
let remaining=1500, deadline=null, interval=null;
function drawTimer(){
 const m=String(Math.floor(remaining/60)).padStart(2,'0'), sec=String(remaining%60).padStart(2,'0');
 $('#timer').textContent=arDigits(`${m}:${sec}`);
 const ring=$('#timer-ring');
 if(ring){
   const p=Math.max(0,Math.min(100,remaining/1500*100));
   ring.style.background=`conic-gradient(from 180deg,#ff8a5c 0%,#7a5cff ${p}%,#eae4f8 ${p}%)`;
   ring.classList.toggle('running',!!interval);
   ring.classList.toggle('focus-mode',!!interval);
 }
}
function stopTimer(){clearInterval(interval);interval=null;deadline=null;}
$('#timer-start').addEventListener('click',()=>{ if(interval){remaining=Math.max(0,Math.ceil((deadline-Date.now())/1000));stopTimer();$('#timer-start').textContent='كمّل التركيز';$('#timer-status').textContent='متوقف مؤقتًا';drawTimer();return;} if(!remaining) remaining=1500;deadline=Date.now()+remaining*1000;$('#timer-start').textContent='إيقاف مؤقت';$('#timer-status').textContent='ركز، أنت قدّها';interval=setInterval(()=>{remaining=Math.max(0,Math.ceil((deadline-Date.now())/1000));drawTimer();if(!remaining){stopTimer();$('#timer-start').textContent='ابدأ من جديد';$('#timer-status').textContent='أحسنت! خد استراحة';drawTimer();}},250); drawTimer(); });
$('#timer-reset').addEventListener('click',()=>{stopTimer();remaining=1500;drawTimer();$('#timer-start').textContent='ابدأ التركيز';$('#timer-status').textContent='جاهز تبدأ؟';});
// Subject guide based on the Ministry's 2025/2026 general-secondary decision.

function renderCatalog(){
 const system=EDUCATION[data.system], groups=system.subjects[data.grade], choices=Object.keys(groups); if(!groups[data.branch]) data.branch=choices[0];
 save();
 $('#subject-catalog').innerHTML=`<div class="subject-heading"><div><span class="eyebrow">دليل المواد · ${system.name}</span><h2>مواد ${names[data.grade]}</h2><p>قائمة تخطيط استرشادية، وليست اعتمادًا لتوزيع العام الحالي. راجع ${data.system==='azhar'?'معهدك وقطاع المعاهد الأزهرية؛ وقد تختلف تفاصيل الفقه والمواد الإضافية بحسب المذهب والمعهد':'مدرستك وأحدث قرارات الوزارة'}. الشروح المتاحة تأسيسية مشتركة بين الصفوف، وليست توزيعًا رسميًا للمنهج.</p></div></div><div class="branch-control"><label for="branch">الشعبة</label><select id="branch">${choices.map(c=>`<option ${c===data.branch?'selected':''}>${c}</option>`).join('')}</select><span>${ar(groups[data.branch].length)} مادة في الدليل</span><a class="add-link" style="margin:0" href="${system.url}" target="_blank" rel="noopener noreferrer">${system.source} ↗</a></div><div class="subject-grid">${groups[data.branch].map((name,i)=>{const lessons=subjectLessons(name);return `<article class="subject-tile"><span class="feature-icon ${['lilac','peach','mint','yellow'][i%4]}"><span aria-hidden="true" style="font-size:20px;line-height:1">${subjectEmoji(name)}</span></span><b>${name}</b><small>${ar(lessons.length)} درس تأسيسي · شرح ومثال وتدريب</small><button class="btn secondary" data-subject="${escapeText(name)}">تصفّح المادة ←</button><a href="${system.url}" target="_blank" rel="noopener noreferrer">المصدر الرسمي ↗</a></article>`;}).join('')}</div>`;
 $('#branch').onchange=e=>{data.branch=e.target.value;save();renderCatalog();renderLessons();renderQuizList();};
 renderCurriculumPlan();
}
// The student enters titles from their own book; these are not a verified syllabus.
let planTerm = 'الأول';
function renderCurriculumPlan(){
 const container=$('#curriculum-plan');
 const subjects=profileSubjects(data);
 const entries=data.curriculumPlan.filter(item=>item && item.system===data.system && item.grade===data.grade && item.branch===data.branch && item.term===planTerm);
 const done=entries.filter(item=>item.done).length;
 container.innerHTML=`<div class="plan-heading"><div><span class="eyebrow">من كتابك إلى خطتك</span><h2>دروس المنهج بتاعك</h2><p>اكتب عناوين الدروس من كتابك أو توزيع مدرستك للعام الحالي. القائمة دي من إضافتك، مش منهج معتمد من المنصة. راجع المذهب واللغة المقررين عليك.</p></div><label>الترم <select id="plan-term"><option ${planTerm==='الأول'?'selected':''}>الأول</option><option ${planTerm==='الثاني'?'selected':''}>الثاني</option></select></label></div>
 <form id="curriculum-plan-form" class="curriculum-plan-form"><label>المادة<select id="plan-subject">${subjects.map(name=>`<option>${escapeText(name)}</option>`).join('')}</select></label><label>عنوان الدرس من كتابك<input id="plan-title" maxlength="160" required placeholder="مثال: عنوان الدرس كما في الكتاب"></label><button class="btn primary" type="submit">أضف الدرس</button></form>
 <p class="quiz-meta" role="status">${ar(done)} من ${ar(entries.length)} دروس تمت مراجعتها · محفوظة على هذا الجهاز للصف والشعبة والترم</p>
 <div class="plan-list">${entries.length?entries.map(item=>`<article class="plan-item"><label><input type="checkbox" data-plan-check="${escapeText(item.id)}" ${item.done?'checked':''}><span><b>${escapeText(item.title)}</b><small>${escapeText(item.subject)}</small></span></label><div><button type="button" class="btn secondary" data-subject="${escapeText(item.subject)}">مراجعة تأسيسية ←</button><button type="button" class="plan-delete" data-plan-delete="${escapeText(item.id)}" aria-label="حذف ${escapeText(item.title)}">حذف</button></div></article>`).join(''):'<p class="plan-empty">لسه مفيش دروس في الترم ده. افتح كتابك وأضف أول عنوان.</p>'}</div>`;
 $('#plan-term').onchange=e=>{planTerm=e.target.value;renderCurriculumPlan();};
 $('#curriculum-plan-form').onsubmit=e=>{e.preventDefault();const title=$('#plan-title').value.trim(), subject=$('#plan-subject').value;if(!title || !subjects.includes(subject))return;data.curriculumPlan.push({id:Date.now().toString(36)+Math.random().toString(36).slice(2),system:data.system,grade:data.grade,branch:data.branch,term:planTerm,subject,title,done:false});save();renderCurriculumPlan();};
}
document.addEventListener('change',e=>{const id=e.target.dataset.planCheck;if(!id)return;const entry=data.curriculumPlan.find(item=>item.id===id && item.system===data.system && item.grade===data.grade && item.branch===data.branch && item.term===planTerm);if(entry){entry.done=e.target.checked;save();renderCurriculumPlan();}});
document.addEventListener('click',e=>{const button=e.target.closest('[data-plan-delete]');if(!button)return;const index=data.curriculumPlan.findIndex(item=>item.id===button.dataset.planDelete && item.system===data.system && item.grade===data.grade && item.branch===data.branch && item.term===planTerm);if(index!==-1){data.curriculumPlan.splice(index,1);save();renderCurriculumPlan();}});
for (const lesson of LESSONS) BANK['اختبار: ' + lesson.title] = lesson.questions;
let lessonFilter='الكل', lessonSearch='';
function availableLessons(){const ids=new Set(profileSubjects(data).flatMap(n=>subjectLessons(n).map(l=>l.id)));return LESSONS.filter(l=>ids.has(l.id));}
function progressKey(l){return [data.system,data.grade,data.branch,l.id].join(':');}
function renderLessonCards(){
 const pool=lessonFilter==='الكل'?availableLessons():subjectLessons(lessonFilter);
 const visible=pool.filter(l=>[l.title,l.description,l.subject].join(' ').includes(lessonSearch.trim()));
 $('#lesson-count').textContent=ar(visible.length)+' درس تأسيسي متاح';
 $('#lesson-cards').innerHTML=visible.length?visible.map(l=>{
  const done=data.completed.includes(progressKey(l));
  return `<article class="panel lesson-card"><span class="lesson-category">${subjectEmoji(l.subject)} ${escapeText(l.subject)} ${done?'· تمت المراجعة ✓':''}</span><h2>${escapeText(l.title)}</h2><p>${escapeText(l.description)}</p><div class="lesson-card-bottom"><span>شرح · مثال · ${ar(l.questions.length)} سؤال</span><button class="btn secondary" data-lesson="${l.id}">افتح الدرس ←</button></div></article>`;
 }).join(''):'<div class="panel empty"><span>✧</span>لا توجد دروس مطابقة. جرّب بحثًا آخر أو راجع المصدر الرسمي للمادة.</div>';
}
function renderLessons(filter='الكل'){
 const categories=['الكل',...profileSubjects(data)]; lessonFilter=categories.includes(filter)?filter:'الكل';
 $('#lessons-app').innerHTML=`<div class="lesson-toolbar"><label for="lesson-filter">المادة</label><select id="lesson-filter">${categories.map(c=>`<option ${c===lessonFilter?'selected':''}>${escapeText(c)}</option>`).join('')}</select><label for="lesson-search">ابحث عن درس</label><input type="search" id="lesson-search" placeholder="عنوان الدرس أو موضوعه" value="${escapeText(lessonSearch)}"><span id="lesson-count" role="status"></span></div><p class="quiz-meta">${EDUCATION[data.system].name} · ${names[data.grade]} · ${data.branch} — مفاهيم تأسيسية، راجع كتابك لتحديد المقرر. دروس اللغات الحالية للإنجليزية والفرنسية فقط، بحسب اللغة التي تدرسها.</p><div class="lesson-grid" id="lesson-cards"></div>`;
 renderLessonCards();
 $('#lesson-filter').onchange=e=>{lessonFilter=e.target.value;renderLessonCards();};
 $('#lesson-search').oninput=e=>{lessonSearch=e.target.value;renderLessonCards();};
}
function openLesson(id){
 const l=availableLessons().find(x=>x.id===id);if(!l)return;
 const system=EDUCATION[data.system];
 const sections=l.sections||[{title:'الشرح خطوة بخطوة',paragraphs:l.points}];
 const examples=l.examples||[{question:l.questions[0].q,steps:['حدد المطلوب ثم استرجع القاعدة في الملخص.','الإجابة: '+l.questions[0].options[l.questions[0].answer],l.questions[0].explain]}];
 $('#lessons-app').innerHTML=`<article class="panel lesson-detail"><button class="btn secondary" id="lessons-back">→ دروس المادة</button><div class="lesson-title"><span class="lesson-category">${escapeText(l.subject)} · تأسيس ومراجعة</span><h2>${escapeText(l.title)}</h2><p>${escapeText(l.description)}</p></div><h3>هتتعلم إيه؟</h3><p>${escapeText(l.description)}</p>${sections.map(section=>`<section class="explanation"><h3>${escapeText(section.title)}</h3>${section.paragraphs.map(p=>`<p>${escapeText(p)}</p>`).join('')}</section>`).join('')}<section class="worked-example"><h3>مثال محلول</h3>${examples.map(ex=>`<h4>${escapeText(ex.question)}</h4><ol>${ex.steps.map(step=>`<li>${escapeText(step)}</li>`).join('')}</ol>`).join('')}</section><h3>ملخص سريع</h3><ol>${l.points.map(x=>`<li>${escapeText(x)}</li>`).join('')}</ol><div class="notice"><span class="notice-icon" aria-hidden="true">✦</span><div><b>خلي بالك</b><p>${escapeText((l.mistakes||['اربط القاعدة بالمثال، ثم حاول حل التدريب بنفسك قبل الاطلاع على التصحيح.']).join(' '))}</p>هذه مادة تأسيسية من إعداد المنصة، وليست نصًا من الكتاب الرسمي أو تغطية كاملة لوحدة مقررة. ${data.system==='azhar'?'في القرآن راجع المصحف ومعلمك، وفي الفقه التزم بكتاب مذهبك المقرر.':''}</div></div><div class="quiz-actions"><button class="btn primary" data-lesson-quiz="${l.id}">اختبر فهمك ←</button><button class="btn secondary" id="complete-lesson">${data.completed.includes(progressKey(l))?'إلغاء علامة المراجعة':'علّم كمراجَع ✓'}</button><a class="btn secondary" href="${system.url}" target="_blank" rel="noopener noreferrer">${system.source} ↗</a></div><p class="quiz-meta">علامة المراجعة محفوظة على جهازك لهذا الصف والشعبة.</p></article>`;
 $('#lessons-back').onclick=()=>renderLessons(lessonFilter);
 $('#complete-lesson').onclick=()=>{const k=progressKey(l);data.completed=data.completed.includes(k)?data.completed.filter(x=>x!==k):[...data.completed,k];save();openLesson(id);};
 window.scrollTo(0,0);
}
function renderQuizList(){
 const lessons=availableLessons();
 $('#quiz-app').innerHTML=`<p class="quiz-meta">${EDUCATION[data.system].name} · ${names[data.grade]} · ${data.branch} — تدريبات تأسيسية واختبارات للدروس المتاحة · لا تغطي المنهج كاملًا</p><div class="quiz-options">${lessons.map(l=>`<article class="quiz-card"><span class="lesson-category">${subjectEmoji(l.subject)} ${escapeText(l.subject)}</span><h3>${escapeText(l.title)}</h3><p>${ar(l.questions.length)} سؤال · تصحيح وشرح بعد التسليم</p><button type="button" class="btn secondary" data-quiz="${escapeText('اختبار: '+l.title)}">ابدأ التدريب ←</button></article>`).join('')}</div>`;
}
function openQuiz(name){ const questions=BANK[name]; if(!questions)return; $('#quiz-app').innerHTML=`<div class="section-heading"><div><span class="eyebrow">تدريب تأسيسي · ${escapeText(name)}</span><h2>جاوب على الأسئلة</h2><p>الأسئلة دي مش نموذج امتحان رسمي ولا تغطي المنهج كاملًا.</p></div></div><form id="quiz-form">${questions.map((item,i)=>`<div class="quiz-question"><h3>${i+1}. ${escapeText(item.q)}</h3>${item.options.map((option,j)=>`<label class="quiz-answer"><input type="radio" name="q${i}" value="${j}" required>${escapeText(option)}</label>`).join('')}</div>`).join('')}<div class="quiz-actions"><button class="btn primary" type="submit">سلّم الإجابات</button><button class="btn secondary" type="button" id="quiz-back">العودة للتدريبات</button></div></form>`;
 $('#quiz-back').onclick=renderQuizList; $('#quiz-form').onsubmit=e=>{e.preventDefault(); const form=e.currentTarget; let score=0; questions.forEach((item,i)=>{ const selected=Number(form.elements['q'+i].value); if(selected===item.answer) score++; const node=form.querySelectorAll('.quiz-question')[i]; node.insertAdjacentHTML('beforeend',`<div class="quiz-feedback"><b>${selected===item.answer?'إجابة صحيحة ✓':'الإجابة الصحيحة: '+escapeText(item.options[item.answer])}</b><br>${escapeText(item.explain)}</div>`); }); form.querySelectorAll('input').forEach(x=>x.disabled=true); form.querySelector('button[type=submit]').remove(); form.insertAdjacentHTML('afterbegin',`<p class="quiz-summary" role="status">نتيجتك: ${ar(score)} من ${ar(questions.length)} ✦</p>`); form.onsubmit=e=>e.preventDefault(); window.scrollTo(0,0); };
}
document.addEventListener('click',e=>{const subject=e.target.closest('[data-subject]');if(subject){lessonSearch='';renderLessons(subject.dataset.subject);location.hash='lessons';}const button=e.target.closest('[data-quiz]');if(button)openQuiz(button.dataset.quiz);const lesson=e.target.closest('[data-lesson]');if(lesson)openLesson(lesson.dataset.lesson);const quiz=e.target.closest('[data-lesson-quiz]');if(quiz){const l=LESSONS.find(x=>x.id===quiz.dataset.lessonQuiz);if(l){location.hash='exams';openQuiz('اختبار: '+l.title);}}});
renderCatalog();renderQuizList();renderLessons();
drawTimer();
$('#task-date').value=localDate();$('#today').textContent=new Intl.DateTimeFormat('ar-EG',{weekday:'long',day:'numeric',month:'long'}).format(new Date());updateGrade();renderTasks();showPage();
