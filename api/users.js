import { users } from '../lib/core.js';
import { handler } from '../lib/http.js';

export const POST = handler(users);
