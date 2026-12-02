// Every <ion-*> tag of a component template must be imported by that component from @ionic/angular
// (standalone components, the default since Ionic 9): a tag is only registered by the component that
// imports its class (otherwise it stays an inert element, e.g. tabs that do not switch).
// The lazy-loaded build (@ionic/angular/lazy) and the deprecated IonicModule register nothing and are refused.
// Usage: node scripts/check-ionic-imports.mjs (from front/); exits 1 on a problem.
import fs from 'node:fs';
import path from 'node:path';

const root = 'src/app';
const files = fs.readdirSync(root, { recursive: true }).map(f => path.join(root, f)).filter(f => f.endsWith('.ts') && !f.endsWith('.spec.ts'));
const toClass = tag => tag.split('-').map(p => p[0].toUpperCase() + p.slice(1)).join('');
const problems = [];

for (const file of files) {
  const src = fs.readFileSync(file, 'utf8');
  if (/from\s+['"]@ionic\/angular\/lazy['"]/.test(src)) problems.push(`${file}: imports @ionic/angular/lazy (use @ionic/angular)`);
  if (/\bIonicModule\b/.test(src)) problems.push(`${file}: uses the deprecated IonicModule (import each component from @ionic/angular)`);
  if (!file.endsWith('.component.ts')) continue;
  let template = '';
  const html = file.replace(/\.ts$/, '.html');
  if (fs.existsSync(html)) template += fs.readFileSync(html, 'utf8');
  const inline = src.match(/template:\s*`([\s\S]*?)`/);
  if (inline) template += inline[1];
  template = template.replace(/<!--[\s\S]*?-->/g, '');
  const standalone = [...src.matchAll(/import\s*\{([^}]*)\}\s*from\s*['"]@ionic\/angular['"]/g)]
    .flatMap(m => m[1].split(',').map(s => s.trim()));
  for (const tag of new Set([...template.matchAll(/<(ion-[a-z-]+)/g)].map(m => m[1]))) {
    const cls = toClass(tag);
    if (!standalone.includes(cls) || !new RegExp(`imports:\\s*\\[[^\\]]*\\b${cls}\\b`).test(src)) {
      problems.push(`${file}: <${tag}> needs ${cls} from @ionic/angular in its imports`);
    }
  }
}

if (problems.length) {
  console.error(problems.join('\n'));
  process.exit(1);
}
console.log(`Ionic imports OK (${files.length} files checked)`);
