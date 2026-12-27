/**
 * The lines of `source` between `// #region name` and `// #endregion name`, without their common
 * indentation and without the markers of nested regions. Throws when the region is missing, so the
 * site's build fails rather than showing an empty block.
 */
export function region(source, name) {
  const lines = source.split('\n');
  const marker = (line) => line.trim();
  const start = lines.findIndex((line) => marker(line) === `// #region ${name}`);
  const end = lines.findIndex((line) => marker(line) === `// #endregion ${name}`);
  if (start < 0 || end <= start) {
    throw new Error(`No region "${name}" in the embedded file`);
  }
  const body = lines.slice(start + 1, end).filter((line) => !/^\/\/ #(end)?region /.test(marker(line)));
  const indent = Math.min(
    ...body.filter((line) => line.trim()).map((line) => line.length - line.trimStart().length),
  );
  return body
    .map((line) => line.slice(indent))
    .join('\n')
    .trimEnd();
}
