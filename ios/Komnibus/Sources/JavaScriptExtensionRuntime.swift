import Foundation
import JavaScriptCore

public final class JavaScriptExtensionRuntime {
    private let context: JSContext

    public init() {
        self.context = JSContext() ?? JSContext(virtualMachine: JSVirtualMachine())
    }

    public func evaluateScript(_ script: String) -> String? {
        context.evaluateScript(script)?.toString()
    }
}
