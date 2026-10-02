'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { quizQuestionIndices } = require('../src/main/webapp/assets/js/games.js');

test('draws twelve unique questions, three from each personality axis', () => {
    const seen = new Set();
    for (let run = 0; run < 500; run++) {
        const drawn = quizQuestionIndices(20);
        assert.equal(drawn.length, 12);
        assert.equal(new Set(drawn).size, 12);
        for (let axis = 0; axis < 4; axis++) {
            for (const index of drawn.slice(axis * 3, axis * 3 + 3)) assert.equal(Math.floor(index / 5), axis);
        }
        drawn.forEach(index => seen.add(index));
    }
    assert.equal(seen.size, 20);
});

test('redraws from the pool without changing the server axis order', () => {
    assert.notDeepEqual(quizQuestionIndices(20, () => 0), quizQuestionIndices(20, () => .999));
    for (const count of [0, 8, 19, 21]) assert.throws(() => quizQuestionIndices(count), RangeError);
});

test('twenty question texts have matching scene and illustration entries', () => {
    const app = readFileSync(require.resolve('../src/main/webapp/assets/js/app.js'), 'utf8');
    const arcade = readFileSync(require.resolve('../src/main/webapp/assets/js/games.js'), 'utf8');
    const questionBlock = app.match(/const questions = \[([\s\S]*?)\n    \];/)[1];
    assert.equal((questionBlock.match(/^\s*\['/gm) || []).length, 20);
    const scenes = arcade.match(/const scenes = (\[[^\n]+\]);/)[1];
    const glyphs = arcade.match(/const glyphs = (\[[^\n]+\]);/)[1];
    assert.equal(JSON.parse(scenes.replaceAll("'", '"')).length, 20);
    assert.equal(JSON.parse(glyphs.replaceAll("'", '"')).length, 20);
});
