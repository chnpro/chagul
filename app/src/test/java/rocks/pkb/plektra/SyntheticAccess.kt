package rocks.pkb.plektra

// Only for positive controls with test doubles and the existing loopback protocol servers.
internal object SyntheticAccess : ExternalAccess {
    override val cloudSpeech = true
    override val repositories = true
}
