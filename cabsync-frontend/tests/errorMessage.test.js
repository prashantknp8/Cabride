import { test } from 'node:test';
import assert from 'node:assert/strict';
import { errorMessage } from '../src/api/errorMessage.js';
test('business conflict message', () => assert.equal(errorMessage({response:{status:409,data:{message:'Ride changed'}}}), 'Ride changed'));
test('server details hidden', () => assert.equal(errorMessage({response:{status:500,data:{message:'SQL secret'}}}), 'Server error. Check server state before retrying.'));
test('network and timeout', () => { assert.match(errorMessage({code:'ERR_NETWORK'}), /Cannot reach/); assert.match(errorMessage({code:'ECONNABORTED'}), /timed out/); });
test('non-string response', () => assert.match(errorMessage({response:{status:403,data:{message:{}}}}), /not authorized/));
