#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

@interface EmbeddedJvmBridge : NSObject

/// Starts headless Suwayomi-Server inside an embedded OpenJDK 21 Zero runtime on a background pthread.
+ (BOOL)startSuwayomiWithJreDir:(NSString *)jreDir
                        jarPath:(NSString *)jarPath
                        rootDir:(NSString *)rootDir
                           port:(NSInteger)port
                          error:(NSError * _Nullable * _Nullable)error;

/// Returns YES if the embedded JVM has already been launched in this process.
+ (BOOL)isJvmStarted;

@end

NS_ASSUME_NONNULL_END
