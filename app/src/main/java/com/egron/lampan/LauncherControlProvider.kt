package com.egron.lampan

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle

/** Explicit, limited IPC for the installed AirTV package. Android validates callingPackage. */
class LauncherControlProvider : ContentProvider() {
    override fun onCreate():Boolean=true
    override fun call(method:String,arg:String?,extras:Bundle?):Bundle {
        if(callingPackage!="dev.airtv.launcher")throw SecurityException("AirTV only")
        return when(method){
            "state"->AudioCaptureService.launcherState()
            "adjust"->Bundle().apply{putBoolean("accepted",AudioCaptureService.launcherAdjust(extras?.getInt("delta",0)?:0))}
            "stop"->Bundle().apply{putBoolean("accepted",AudioCaptureService.launcherStop())}
            else->throw IllegalArgumentException("Unknown operation")
        }
    }
    override fun query(uri:Uri,projection:Array<out String>?,selection:String?,selectionArgs:Array<out String>?,sortOrder:String?):Cursor?=throw UnsupportedOperationException()
    override fun getType(uri:Uri):String?=null
    override fun insert(uri:Uri,values:ContentValues?):Uri?=throw UnsupportedOperationException()
    override fun delete(uri:Uri,selection:String?,selectionArgs:Array<out String>?):Int=throw UnsupportedOperationException()
    override fun update(uri:Uri,values:ContentValues?,selection:String?,selectionArgs:Array<out String>?):Int=throw UnsupportedOperationException()
}
