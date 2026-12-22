import { opendirSync, openSync, fstatSync, closeSync, readSync, constants } from 'node:fs'
import { join } from 'node:path'

// Runs inside the disposable container after a successful Gradle invocation.
// Input never includes a build directory. Don't follow symlinks or parse test XML
// entities, test stdout, or arbitrary payloads from the repository.
export function gradleTestCount(root = '/work') {
  let remaining = 12000
  let total = 0
  let complete = true
  const header = Buffer.alloc(4096)
  function visit(dir, depth) {
    if (depth > 28 || !complete) return
    const entries = opendirSync(dir)
    try {
      for (let item; (item = entries.readSync()); ) {
        if (--remaining < 0) {
          complete = false
          return
        }
        if (item.name.startsWith('.') || item.isSymbolicLink()) continue
        const path = join(dir, item.name)
        if (item.isDirectory()) {
          if (item.name === 'build') {
            visitReports(path)
          } else visit(path, depth + 1)
        }
      }
    } finally {
      entries.closeSync()
    }
  }
  function visitReports(dir, parts = ['test-results', 'testDebugUnitTest']) {
    if (!complete) return
    const entries = opendirSync(dir)
    try {
      for (let item; (item = entries.readSync()); ) {
        if (--remaining < 0) {
          complete = false
          return
        }
        if (item.isSymbolicLink()) continue
        const path = join(dir, item.name)
        if (parts.length) {
          if (item.name === parts[0] && item.isDirectory()) visitReports(path, parts.slice(1))
          continue
        }
        if (!item.isFile() || !/^TEST-[^/]+\.xml$/.test(item.name)) continue
        const fd = openSync(path, constants.O_RDONLY | constants.O_NOFOLLOW | constants.O_NONBLOCK)
        try {
          if (!fstatSync(fd).isFile()) { complete = false; return }
          const bytes = readSync(fd, header, 0, header.length, 0)
          const tag = /^\s*(?:<\?xml[^>]*>\s*)?<testsuite\s+([^>]+)>/.exec(header.toString('utf8', 0, bytes))?.[1]
          const [tests, skipped, failures, errors] = ['tests', 'skipped', 'failures', 'errors'].map(
            key => Number(new RegExp('(?:^|\\s)' + key + '="(\\d{1,7})"').exec(tag)?.[1])
          )
          if (![tests, skipped, failures, errors].every(Number.isSafeInteger) ||
              failures !== 0 || errors !== 0 || skipped > tests) {
            complete = false
            return
          }
          total += tests - skipped
        } finally {
          closeSync(fd)
        }
      }
    } finally {
      entries.closeSync()
    }
  }
  try { visit(root, 0) } catch { return null }
  return complete ? total : null
}
