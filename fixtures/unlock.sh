#!/bin/sh
case "$1" in
  prepare) cp "$2" "$3" ;;
  unlock) [ "$3" = "locked" ] && printf 'open/%s\nquick-%s\n' "$3" "$4" ;;
  *) exit 2 ;;
esac
