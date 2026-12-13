# chiselWare tools

Shared Scala libraries used by chiselWare cores. These are the building blocks behind every core in the [chiselWare](https://chiselware.org) ecosystem; they are not cores themselves.

## Modules

| Artifact                    | Purpose                                                           |
| --------------------------- | ----------------------------------------------------------------- |
| `chiselware-syn`            | Synthesis support for chiselWare cores                            |
| `chiselware-ipf`            | IP Factory support                                                |
| `chiselware-scalafix-rules` | Scalafix rules that enforce the chiselWare Standard in cores      |
| `chiselware-conformance`    | Checks that a core repository conforms to the chiselWare template |
| `chiselware-verilogheaders` | Standard headers for generated Verilog                            |

## Using the libraries

The libraries are published to Maven Central under `org.chiselware`. A chiselWare core depends on them through its `build.sbt`, for example:

```scala
libraryDependencies += "org.chiselware" %% "chiselware-syn" % "0.11.0"
```

The version matches `chiselWareVersion` in a core's `build.sbt`, so in practice cores created from the [00-000-dff](https://github.com/chiselWare/00-000-dff) template pick up the right versions automatically.

## Building locally

Requirements: JDK 21 and sbt. The [chiselWare dev container](https://github.com/chiselWare/devkit) includes both.

```
sbt publishLocal
```

This builds every module and installs it in your local Ivy repository
(`~/.ivy2/local`), where a core's build can resolve it.

### Conformance template

`chiselware-conformance` embeds a snapshot of the 00-000-dff template under
`modules/conformance/template/`. To refresh it from a local clone:

```
DFF=../00-000-dff sbt conformance/syncTemplate
sbt conformance/checkTemplate   # verify the snapshot matches the clone
```

`DFF` defaults to `../00-000-dff`.

## Documentation

API documentation: Scaladoc for each module, published alongside the artifacts on Maven Central
- [chiselWare Standard](https://github.com/chiselWare/devkit/blob/main/chiselWareStandard.pdf)
- [chiselWare Developers Guide](https://github.com/chiselWare/devkit/blob/main/chiselWareDevGuide.pdf)

## License

Apache-2.0. See [LICENSE](LICENSE).

## Contributing

Issues and pull requests are welcome. Releases are made by the chiselWare
maintainers.
