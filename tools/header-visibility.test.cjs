const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const links=['discover','archive','notes'].map(section=>({dataset:{navSection:section},attributes:{},setAttribute(name,value){this.attributes[name]=value;},removeAttribute(name){delete this.attributes[name];}}));
const events={},classes=new Set(),bar={classList:{toggle(name,on){on?classes.add(name):classes.delete(name);}},querySelectorAll:()=>links};
const window={scrollY:0,addEventListener(name,fn){events[name]=fn;}};
vm.runInNewContext(fs.readFileSync('src/main/webapp/assets/js/header.js','utf8'),{window,document:{querySelector:()=>bar}});
const hidden=()=>classes.has('is-scroll-hidden');
assert(!hidden());window.scrollY=300;events.scroll();assert(hidden());assert(bar.inert);
window.scrollY=100;events.scroll();assert(hidden(),'upward scrolling must not reveal');
window.GogoHeader.reset();assert(hidden(),'reset while scrolled must not reveal');
events.pageshow();assert(hidden());window.scrollY=0;events.scroll();assert(!hidden());assert(!bar.inert);
window.scrollY=-5;events.scroll();assert(!hidden());
const current=()=>links.filter(link=>link.attributes['aria-current']==='page').map(link=>link.dataset.navSection);
links[2].setAttribute('aria-current','page');window.GogoHeader.reset();assert.deepEqual(current(),['notes'],'plain reset preserves server-rendered section');
for(const screen of ['preferences','conditions','games','roulette','mbti','worldcup','result']) {
    window.GogoHeader.reset(screen);assert.deepEqual(current(),['discover'],screen);
}
window.GogoHeader.reset('archive');assert.deepEqual(current(),['archive']);
events.pageshow({type:'pageshow'});assert.deepEqual(current(),['archive']);
for(const screen of ['start','mypage']) {window.GogoHeader.reset(screen);assert.deepEqual(current(),[]);}
console.log('Header only appears at page top; scrolling up midway and restoration do not reveal it.');
