const assert = require('node:assert/strict');
const { GogoTravelTournament } = require('../src/main/webapp/assets/js/worldcup.js');
const places = n => Array.from({length:n}, (_,i) => ({placeId:i+1,name:'Place '+(i+1)}));
for (let n = 2; n <= 32; n++) {
    const source = places(n), original = JSON.stringify(source);
    const game = new GogoTravelTournament(source,n,()=>0.5);
    const pairs = [];
    while (!game.winner) {
        assert.equal(game.pair.length,2);
        pairs.push(game.pair.map(p=>p.placeId));
        game.choose(game.pair[0].placeId);
    }
    assert.equal(game.history.length,n-1);
    assert.equal(game.totalMatches,n-1);
    assert(source.some(p=>p.placeId===game.winner.placeId));
    assert.throws(()=>game.choose(game.winner.placeId),RangeError);
    for (let i = pairs.length-1; i >= 0; i--) {
        assert(game.undo());
        assert.equal(game.winner,null);
        assert.deepEqual(game.pair.map(p=>p.placeId),pairs[i]);
    }
    assert.equal(game.undo(),false);
    assert.equal(JSON.stringify(source),original);
}
for (const n of [4,8,16,32]) {
    const game = new GogoTravelTournament(places(40),n);
    assert.equal(game.roster.length,n);
    assert(game.roster.every(p=>p.placeId<=n));
    assert.throws(()=>game.choose(100),RangeError);
}
assert.throws(()=>new GogoTravelTournament(places(1)),RangeError);
assert.throws(()=>new GogoTravelTournament(places(4),1),RangeError);
assert.equal(new GogoTravelTournament([...places(4),...places(4)],8).roster.length,4);
console.log('Worldcup: 2–32 entrants, standard rounds, byes, undo, deduplication and input immutability passed.');
