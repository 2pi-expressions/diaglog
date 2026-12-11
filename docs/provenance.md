# How DiagLog came to be

What I wanted from a production log was a way to see what the program had been
doing before it failed. Turning up logging afterward meant waiting for the
problem to happen again, and by then the conditions that caused it might have
changed. I've worked on that problem both personally and at work, building and
applying different versions of these ideas since around 2000.

What brought me back to sharing it was the possibility of giving a coding agent
that same record. An agent can start investigating while the details are still
available, and a person can check its explanation against the original events.
I still want those details when I'm the one doing the investigation. The
principles behind it come from having to find out what actually happened in
running software.
[Why DiagLog exists](users/why.md)

## What made it worth sharing now

AI helped me turn practices I'd already put to work into a library and tools
other people could pick up. I wanted to learn where that help made a difference
and where my experience was still needed. With a limited amount of time, I
could finally see a way to make the library, examples and guides useful beyond
my own projects. That made the effort of sharing them worthwhile.

People have good reasons for using the logging tools they already know. The
part I wanted to share was how to keep enough history to explain the first
occurrence. Agents give that an additional use, and the old problem of chasing
an intermittent failure is still there for everyone else.

## The work behind a usable release

I chose to put substantial time into combating slop and catching other quality
problems before release. A logging library runs inside somebody else's
application, so retaining the right evidence and keeping the cost bounded both
had to be demonstrated. The checks exercise actual logging providers in
separate processes, put the retention limits under load with a small heap, and
drive the command line and desktop viewer through their own entry points.
Coverage reports name the suites that ran and show where cases still need
attention. I reviewed the design and important implementation paths personally.
My line-by-line review covered part of the source.
[What the runtime checks exercise](contributors/runtime-qualification.md)

I put similar effort into the documentation. The runnable examples produce real
logs and run them through the built CLI. The build compares the output with the
checked-in recordings and checks marked documentation snippets against their
source. A reader can use the tutorial to get started and the same example files
to check a diagnosis. The plugin and skills put that guidance within reach of
an agent. The build checks that the links in its skills and commands resolve
inside the package.
[Run the examples](../examples/README.md) · [Agent setup](users/agent-plugin.md)

Getting the code to people is part of the work too. I prepared a release path
that checks adapter dependencies and stages the library artifacts, sources,
JavaDoc, and runnable tools for review. Users should be able to adopt a release
as ordinary Java dependencies or run an inspection tool without setting up a
contributor checkout.
[Build and release](contributors/releasing.md)

## Working from the recording

When an automated diagnosis sounds plausible, I want to be able to go back to
the log and see which events support it. That's also how I'd investigate the
problem myself. If you're wondering whether an agent would help, you can try an
example both ways and see what it adds. And if you already use agents for
troubleshooting, the library, inspection tools, and skills give you a way to
put the original evidence in front of them.

## A shared home for the work

I still use DiagLog in my Java work. I’ll probably come back to it when I run
into something that needs doing.

I’d be grateful for feedback and contributions. The 2π Expressions profile
explains why I wanted a common home for this work.
[About 2π Expressions](https://github.com/2pi-expressions)
