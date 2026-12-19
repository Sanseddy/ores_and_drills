// Self-contained example fluid. Replace its ID with your modpack's actual fluid to integrate pipes.
StartupEvents.registry('fluid', event => {
  event.create('ores_and_drills:example_steam').displayName('Example Steam')
})
