import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { Script } from 'node:vm';
const html = await readFile(new URL('../index.html', import.meta.url), 'utf8');
const js = await readFile(new URL('../study.js', import.meta.url), 'utf8');
test('secondary school foundation exposes its pages and grades', () => {
  for (const page of ['home','curriculum','planner','exams','focus']) assert.match(html, new RegExp(`id="${page}"`));
  for (const grade of ['الأول الثانوي','الثاني الثانوي','الثالث الثانوي']) assert.ok(html.includes(grade));
});
test('links to official resources and labels unfinished content', () => {
  assert.match(html, /https:\/\/studentbooks\.moe\.gov\.eg\//);
  assert.match(html, /https:\/\/moe\.gov\.eg\/ar\/elearningenterypage\/e-learning/);
  assert.match(html, /وليست امتحانات رسمية أو تغطية كاملة للمنهج/);
});
test('application script parses', () => assert.doesNotThrow(() => new Script(js)));

test('question bank has valid answer indices', async () => {
  const source = await readFile(new URL('../question-bank.js', import.meta.url), 'utf8');
  const { runInNewContext } = await import('node:vm');
  const bank = runInNewContext(source + '\nBANK');
  for (const questions of Object.values(bank)) for (const q of questions) {
    assert.ok(q.q && q.explain);
    assert.ok(Number.isInteger(q.answer) && q.answer >= 0 && q.answer < q.options.length);
  }
});

test('lessons each contain explanations and valid multiple-choice exercises', async () => {
  const source = await readFile(new URL('../lessons.js', import.meta.url), 'utf8');
  const { runInNewContext } = await import('node:vm');
  const lessons = runInNewContext(source + '\nLESSONS');
  assert.equal(lessons.length, 12);
  assert.equal(new Set(lessons.map(l => l.id)).size, lessons.length);
  for (const lesson of lessons) {
    assert.ok(lesson.points.length && lesson.questions.length);
    for (const q of lesson.questions) assert.ok(q.explain && Number.isInteger(q.answer) && q.answer >= 0 && q.answer < q.options.length);
  }
});

test('both education systems cover every listed subject with valid foundational lessons', async () => {
  const { runInNewContext } = await import('node:vm');
  const source = (await Promise.all(['lessons.js','extra-lessons.js','curriculum.js'].map(p=>readFile(new URL('../'+p,import.meta.url),'utf8')))).join('\n');
  const {lessons,systems,subjectLessons} = runInNewContext(source+'\n({lessons:LESSONS,systems:EDUCATION,subjectLessons})');
  assert.ok(lessons.length >= 33);
  assert.equal(new Set(lessons.map(l=>l.id)).size,lessons.length);
  assert.equal(new Set(lessons.map(l=>l.title)).size,lessons.length);
  for(const system of Object.values(systems)) for(const groups of Object.values(system.subjects)) for(const subjects of Object.values(groups)) {
    assert.equal(new Set(subjects).size,subjects.length);
    for(const subject of subjects) assert.ok(subjectLessons(subject).length,subject+' has no foundation');
  }
  for(const lesson of lessons) for(const q of lesson.questions) {
    assert.ok(q.explain && q.options.length >= 3);
    assert.ok(Number.isInteger(q.answer) && q.answer >= 0 && q.answer < q.options.length);
  }
});

async function app(saved){
  const { JSDOM } = await import('jsdom');
  const dom = new JSDOM(html,{url:'https://nova.test/',runScripts:'outside-only'});
  dom.window.scrollTo=()=>{};
  if(saved) dom.window.localStorage.setItem('nova-secondary-foundation-v1',JSON.stringify(saved));
  for(const p of ['question-bank.js','lessons.js','extra-lessons.js','curriculum.js','study.js']) new Script(await readFile(new URL('../'+p,import.meta.url),'utf8')).runInContext(dom.getInternalVMContext());
  return dom;
}
function change(dom,selector,value){const node=dom.window.document.querySelector(selector);node.value=value;node.dispatchEvent(new dom.window.Event('change',{bubbles:true}));}

test('system, grade and branch selectors scope lessons and quizzes and preserve tasks',async()=>{
 const dom=await app({grade:'2',tasks:[{id:'x',title:'مذاكرة',date:'2026-12-11',done:false}]});
 try {
 const d=dom.window.document;
 assert.equal(d.querySelector('#education-system').value,'general');
 assert.ok(!d.querySelector('#lesson-filter').textContent.includes('الفقه'));
 change(dom,'#education-system','azhar');
 assert.ok(d.querySelector('#lesson-filter').textContent.includes('الفقه'));
 change(dom,'#branch','أدبي');
 assert.ok(!d.querySelector('#lesson-filter').textContent.includes('الفيزياء'));
 assert.ok(!d.querySelector('#quiz-app').textContent.includes('قانون نيوتن'));
 const saved=JSON.parse(dom.window.localStorage.getItem('nova-secondary-foundation-v1'));
 assert.equal(saved.system,'azhar'); assert.equal(saved.branch,'أدبي');assert.equal(saved.tasks.length,1);
 change(dom,'#grade','3');
 assert.equal(d.querySelector('#branch').value,'علمي');
 } finally {dom.window.close();}
});

test('subject opens detailed explanation, completion, search and graded quiz',async()=>{
 const dom=await app({grade:'1',system:'azhar',branch:'علمي',tasks:[]});
 try {
 const d=dom.window.document;
 d.querySelector('[data-subject="الفقه"]').click();
 assert.equal(d.querySelector('#lesson-filter').value,'الفقه');
 d.querySelector('[data-lesson="fiqh-study"]').click();
 assert.ok(d.querySelector('.explanation').textContent.includes('المذهب'));
 assert.ok(d.querySelector('.worked-example li'));
 d.querySelector('#complete-lesson').click();
 assert.ok(d.querySelector('#complete-lesson').textContent.includes('إلغاء'));
 d.querySelector('[data-lesson-quiz]').click();
 const answer=d.querySelector('#quiz-form input[value="0"]'); answer.checked=true;
 d.querySelector('#quiz-form').dispatchEvent(new dom.window.Event('submit',{bubbles:true,cancelable:true}));
 assert.ok(d.querySelector('.quiz-summary').textContent.normalize('NFC').includes('١ من ١'));
 assert.ok(d.querySelector('.quiz-feedback').textContent.includes('الركن'));
 change(dom,'#education-system','general');
 assert.ok(!d.querySelector('#lessons-app').textContent.includes('الشرط والركن'));
 const search=d.querySelector('#lesson-search');search.value='لا يوجد درس بهذا الاسم';search.dispatchEvent(new dom.window.Event('input'));
 assert.ok(d.querySelector('#lesson-cards').textContent.includes('لا توجد'));
 } finally {dom.window.close();}
});

test('saved Azhar profile and progress restore; invalid profile falls back safely',async()=>{
 for(const saved of [{grade:'3',system:'azhar',branch:'أدبي',tasks:[],completed:['azhar:3:أدبي:fiqh-study']},{grade:'999',system:'unknown',branch:'missing',tasks:[],completed:null}]){
 const dom=await app(saved);
 try {
 const d=dom.window.document;
 if(saved.system==='azhar'){
 assert.equal(d.querySelector('#education-system').value,'azhar');
 d.querySelector('[data-subject="الفقه"]').click();
 assert.ok(d.querySelector('#lesson-cards').textContent.includes('تمت المراجعة'));
 }else{assert.equal(d.querySelector('#grade').value,'1');assert.equal(d.querySelector('#education-system').value,'general');}
 }finally{dom.window.close();}
 }
});

test('personal curriculum plan is escaped, persists, and is scoped by profile and term', async()=>{
 const dom=await app({grade:'1',system:'azhar',branch:'علمي',tasks:[]});
 try{
  const d=dom.window.document;
  const add=title=>{d.querySelector('#plan-title').value=title;d.querySelector('#curriculum-plan-form').dispatchEvent(new dom.window.Event('submit',{bubbles:true,cancelable:true}));};
  add('<img src=x onerror=alert(1)>');
  assert.equal(d.querySelector('.plan-item img'),null);
  assert.ok(d.querySelector('.plan-item b').textContent.includes('<img'));
  const check=d.querySelector('[data-plan-check]');check.checked=true;check.dispatchEvent(new dom.window.Event('change',{bubbles:true}));
  assert.ok(d.querySelector('#curriculum-plan [role=status]').textContent.includes('١ من ١'));
  change(dom,'#plan-term','الثاني');assert.equal(d.querySelectorAll('.plan-item').length,0);
  add('درس الترم الثاني');
  change(dom,'#branch','أدبي');assert.equal(d.querySelectorAll('.plan-item').length,0);
  change(dom,'#branch','علمي');assert.equal(d.querySelector('.plan-item b').textContent,'درس الترم الثاني');
  change(dom,'#plan-term','الأول');assert.equal(d.querySelector('[data-plan-check]').checked,true);
  d.querySelector('[data-plan-delete]').click();assert.equal(d.querySelectorAll('.plan-item').length,0);
  const saved=JSON.parse(dom.window.localStorage.getItem('nova-secondary-foundation-v1'));
  assert.equal(saved.curriculumPlan.length,1);assert.equal(saved.curriculumPlan[0].term,'الثاني');
 }finally{dom.window.close();}
});
