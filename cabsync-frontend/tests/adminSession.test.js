import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readSession,dashboardPath} from '../src/utils/session.js';
const token=(role,exp=Date.now()/1000+60)=>`x.${Buffer.from(JSON.stringify({role,exp,userId:'test',sub:'test@example.invalid'})).toString('base64url')}.x`;
test('admin session and route',()=>{assert.equal(readSession(token('ADMIN')).role,'ADMIN');assert.equal(dashboardPath('ADMIN'),'/admin');});
test('existing roles unchanged',()=>{for(const [role,path] of [['CUSTOMER','/passenger'],['DRIVER','/driver']]){assert.equal(readSession(token(role)).role,role);assert.equal(dashboardPath(role),path);}});
test('expired and unknown roles rejected',()=>{assert.equal(readSession(token('ADMIN',0)),null);assert.equal(readSession(token('UNKNOWN')),null);});
