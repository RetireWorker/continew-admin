import { parseSearchWith } from '@tanstack/react-router'

/** Integer literals, whose JS `Number` round trip may round above `Number.MAX_SAFE_INTEGER`. */
const INTEGER_LITERAL = /^-?\d+$/

/**
 * JSON-parses one search value, except for integer literals a JS number cannot hold exactly.
 *
 * Snowflake ids exceed `Number.MAX_SAFE_INTEGER`, so `JSON.parse` rounds them before any route
 * schema sees the value (`919360639351140369` becomes `919360639351140400`). Keeping the raw
 * literal for those values preserves every digit; every other JSON value keeps its previous type.
 */
export function parseSearchValue(value: string): unknown {
  if (INTEGER_LITERAL.test(value) && !Number.isSafeInteger(Number(value))) {
    return value
  }

  return JSON.parse(value)
}

/** Router-level search parser; see {@link parseSearchValue}. */
export const parseSearch = parseSearchWith(parseSearchValue)
