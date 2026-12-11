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
