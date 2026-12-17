import test from 'node:test';
import assert from 'node:assert/strict';
import { flagsFromGraph, confirmedFamily, reverseFamily, declaredKind, relationChanges, applyRelationChoice } from '../js/services/relation-kinds.js';
import { createExplorerGraph } from '../js/pages/network-explorer/graph-model.js';
import { PALETTES, edgeGradient } from '../js/pages/network-canvas-v4/graph-style.js';
const edges = (graph, login = 'a', options = {}) => graph.snapshot(login, { depth: 0, ...options }).nodes.flatMap(node => node.edgeParents.map(ref => ({ ...ref, to: node.id })));
test('parent/child and sibling require exactly matching reciprocal claims, case independent', () => {
  for (const [out, incoming, kind] of [['outParents','inChildren','parent'], ['outChildren','inParents','child'], ['outSiblings','inSiblings','sibling']]) {
    assert.equal(confirmedFamily(flagsFromGraph({[out]:['B'],[incoming]:['b']}, 'b')), kind);
    assert.equal(confirmedFamily(flagsFromGraph({[out]:['b']}, 'b')), null);
  }
  assert.equal(confirmedFamily({outParent:true,inParent:true}), null);
  assert.equal(confirmedFamily({outParent:true,inChild:true,inSibling:true}), null);
  assert.equal(reverseFamily('parent'), 'child');
  assert.equal(reverseFamily('child'), 'parent');
  assert.equal(reverseFamily('sibling'), 'sibling');
});
test('one-way family declaration is not counted; opposite friendship survives, correct direction', () => {
  const graph = createExplorerGraph();
  graph.add({login:'a',outParents:['b'],inFriends:['b']});
  assert.equal(edges(graph).length, 1);
  assert.deepEqual(edges(graph).map(({id,to,relationType,mutual,reverseRelationType})=>({id,to,relationType,mutual,reverseRelationType})), [{id:'b',to:'a',relationType:'friend',mutual:false,reverseRelationType:null}]);
  assert.equal(declaredKind({outParent:true}), 'parent');
  assert.equal(declaredKind({inFriend:true}, 'in'), 'friend');
  graph.add({login:'a',outParents:['b']});
  assert.equal(edges(graph).length,0);
  graph.add({login:'a',outParents:['b'],inParents:['b']});
  assert.equal(edges(graph).length,0);
});
test('family is a full red mutual edge; hide filter excludes family traversal; both shining statuses retained', () => {
  const graph = createExplorerGraph();
  graph.add({login:'a',outParents:['b'],inChildren:['b'],allUsers:[{login:'a',shine:true},{login:'b',shine:true}]});
  assert.deepEqual(graph.getFriends('a'),['b']);
  assert.equal(edges(graph).length,1);
  assert.equal(edges(graph)[0].relationType,'family');
  assert.equal(edges(graph)[0].mutual,true);
  assert.equal(edges(graph)[0].reverseRelationType,'family');
  assert.ok(graph.snapshot('a').nodes.every(n=>n.shining));
  assert.deepEqual(graph.snapshot('a',{hideFamily:true}).nodes.map(n=>n.id),['a']);
  const stops=[];
  edgeGradient({createLinearGradient:()=>({addColorStop:(_,color)=>stops.push(color)})},{},edges(graph)[0],PALETTES.dark);
  assert.deepEqual(stops,['rgba(255,76,92,0.98)','rgba(255,76,92,0.98)']);
});
test('newer withdrawal wins over an older snapshot from the other endpoint', () => {
  const graph = createExplorerGraph(), now = Date.now();
  graph.add({login:'a',outParents:['b'],inChildren:['b']},'a',now-2000);
  graph.add({login:'b',outChildren:['a'],inParents:['a']},'b',now-1000);
  assert.equal(edges(graph).length,1);
  graph.add({login:'a',inChildren:['b'],outFriends:['b']},'a',now);
  assert.deepEqual(edges(graph).map(e=>[e.id,e.to,e.relationType,e.mutual]),[['a','b','friend',false]]);
  graph.add({login:'b',outChildren:['a'],inParents:['a']},'b',now-1000);
  assert.deepEqual(edges(graph).map(e=>[e.relationType,e.mutual]),[['friend',false]]);
});
test('selecting family withdraws prior social relations, preserves attestations; switching back revokes family', async () => {
  const calls=[];
  const service={getUserConnectionsGraph:async()=>({outCloseFriends:['b'],outFriends:['b'],outContacts:['b'],outOfficialAccounts:['b']}),setUserRelation:async ({kind,enabled})=>calls.push([kind,enabled])};
  await applyRelationChoice(service,{login:'a',toLogin:'b',next:'child'});
  assert.deepEqual(calls,[['close_friend',false],['friend',false],['contact',false],['child',true]]);
  assert.deepEqual(relationChanges({outChild:true,outOfficialAccount:true,outShineConfirmed:true},'friend'),[{kind:'child',enabled:false},{kind:'friend',enabled:true}]);
  assert.deepEqual(relationChanges({outSibling:true},'sibling'),[]);
});
