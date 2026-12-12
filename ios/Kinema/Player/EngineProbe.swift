import AetherEngine

// Temporary: proves the engine links. Replaced by the player.
enum EngineProbe {
    static func make() throws -> AetherEngine { try AetherEngine() }
}
