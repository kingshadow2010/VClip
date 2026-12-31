import { readFileSync } from 'node:fs';
import { report } from './trial.mjs';

console.log(report(readFileSync('bare.log', 'utf8'), readFileSync('matched.log', 'utf8'), Number(process.argv[2])));
