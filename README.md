# clj-opengrok

Command Line Interface for OpenGrok

## Requirements

* Java
* Exuberant Ctags

## Installation

* Download `clj-opengrok` from [releases](https://github.com/youngker/clj-opengrok/releases)

```shell
$ cp clj-opengrok /usr/local/bin
                or
$ copy clj-opengrok.bat C:\path\to\bin
```

## Usage

<img align="center" src="https://raw.github.com/youngker/clj-opengrok/master/img/usage.png">

### Indexing

```shell
$ cd /path/to/project
$ clj-opengrok index
```

The index is stored in `.opengrok` inside the project. Use `-s` to index another
directory.

Binaries, archives and directories such as `out`, `target` and `node_modules`
are ignored by default, see `default-ignore-directories` and
`default-ignore-files` in [index.clj](src/clj_opengrok/index.clj). `-i` replaces
these defaults with your own files and directories:

```shell
$ clj-opengrok index -i '*.o:*.log:generated'
```

### Searching

```shell
$ cd /path/to/project/src
$ clj-opengrok search -f text
```

The closest `.opengrok` in the current directory or its parents is used. Use
`-R /path/to/project` to search another project.

### Server

`server` keeps the JVM and the index open, so searches skip the startup time.
One server answers searches for every indexed project. It listens on 127.0.0.1
only, port 7878 unless `--port` is given, but any local user can connect to it.

```shell
$ clj-opengrok server
```

Send one EDN map per connection. The server replies with the same text as the
command line and then closes the connection.

```shell
$ echo '{:dir "~/project/src" :text "text"}' | nc 127.0.0.1 7878
```

`:dir` is required. It is an absolute path, or one starting with `~`, to any
directory inside an indexed project. The other keys are the long option names of
`search`: `:def`, `:ref`, `:path`, `:hist`, `:text`, `:type`, `:sort` (strings)
and `:quiet` (`true` or `false`).

## Building

* Self-contained executable (requires the [Clojure CLI](https://clojure.org/guides/install_clojure))

```shell
$ clojure -T:build bin
$ cp target/clj-opengrok /usr/local/bin
                or
$ copy target\clj-opengrok.bat C:\path\to\bin
```

The build downloads OpenGrok to `lib`. During development, run
`clojure -T:build opengrok` once and then `clojure -M:run`.

### Updating OpenGrok

Change `version` in `build.clj`, then test and build:

```shell
$ clojure -T:build test
$ clojure -T:build bin
```

## License

Copyright (C) 2026 Youngjoo Lee

Author: Youngjoo Lee <youngker@gmail.com>

Distributed under the Eclipse Public License, the same as Clojure.
