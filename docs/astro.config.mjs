import { defineConfig } from 'astro/config';
import { fileURLToPath } from 'node:url';
import mdx from '@astrojs/mdx';
import starlight from '@astrojs/starlight';
import { unified } from '@astrojs/markdown-remark';

import {
  polipagePreset,
  enforcePageShape,
  canonicalSlugs,
  PROFILES,
} from './src/preset/index.js';
import { withTheme } from './src/preset/theme/with-theme.js';
import { rehypeInlineCodeBreaks } from './src/preset/theme/inline-code-breaks.js';

// The preset lives at docs/src/preset/. It's vendored from the
// sdk-docs-preset reference repo; see docs/src/preset/README.md.
// The `@preset` alias is what every MDX file uses to import shared
// components (e.g. `@preset/components/ApiKeyCallout.astro`) and the
// shared CSS path (`@preset/styles/poli-page.css`).
const presetRoot = fileURLToPath(new URL('./src/preset', import.meta.url));

// This site has no home page (`/` redirects to Install), so `index.mdx` is not
// a required page. Filtered in place, before the lint is built, because the
// lint and the sidebar both read the profile from this shared object.
PROFILES.integration.requiredPages = PROFILES.integration.requiredPages.filter(
  (page) => page !== 'index.mdx',
);

// The page-set lint, with the integration profile. It goes in both places:
// `markdown.processor` lints `.md` pages, `mdx()` lints `.mdx` pages.
const lint = [enforcePageShape, [canonicalSlugs, { profile: 'integration' }]];

// `@repo` is the repository root: pages embed their snippets from files the build compiles.
const repoRoot = fileURLToPath(new URL('..', import.meta.url));

// Run `astro build` from this folder (`npm run build` in docs/): the preset
// and the lint read the pages from the working directory.
export default defineConfig({
  site: 'https://poli-page.github.io',
  base: '/spring-boot',
  // The SDK and integration docs have no home page: `/` opens on Install.
  redirects: { '/': '/spring-boot/getting-started/install/' },
  vite: {
    resolve: {
      alias: { '@preset': presetRoot, '@repo': repoRoot },
    },
  },
  markdown: {
    // `.mdx` pages inherit the chip plugin from here. Not in `mdx()` too: a
    // `rehypePlugins` there replaces this list, and with it Expressive Code and
    // the heading anchors that the integrations add to it.
    processor: unified({ remarkPlugins: lint, rehypePlugins: [rehypeInlineCodeBreaks] }),
  },
  integrations: [
    starlight(
      withTheme(
        polipagePreset({
          profile: 'integration',
          framework: 'Spring Boot',
          repo: 'poli-page/spring-boot',
        }),
      ),
    ),
    // After starlight(), so Starlight uses this mdx() instead of its own.
    // `gfm: true`: a standalone mdx() gets no GFM default under Astro 6, so
    // Markdown tables on .mdx pages would build as raw text.
    mdx({ optimize: true, gfm: true, remarkPlugins: lint }),
  ],
});
