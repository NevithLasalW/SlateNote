# Keep ViewBinding inflate/bind methods
-keepclassmembers class * implements androidx.viewbinding.ViewBinding {
    public static ** inflate(...);
    public static ** bind(...);
}

# Keep ViewModel constructors instantiated by ViewModelProvider.Factory
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    public <init>(...);
}

# Keep Application class
-keep public class com.slatenote.app.SlateNoteApp
