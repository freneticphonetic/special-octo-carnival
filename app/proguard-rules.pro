# Add targeted rules when enabling release shrinking.
# JNI resolves this specialized method by name and descriptor, not Function1.invoke(Object).
-keep class com.k2fsa.sherpa.onnx.NativeAudioCallback { *; }
