package com.example.wifisensemobile.viewmodel

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.wifisensemobile.data.AppContainer

/** Builds every feature ViewModel from the manual [AppContainer]. */
fun appViewModelFactory(c: AppContainer): ViewModelProvider.Factory = viewModelFactory {
    initializer { NetworksViewModel(c.scanRepository) }
    initializer { MapViewModel(c.scanRepository, c.surveyRepository, c.positioningPrefs, c.arAvailable, c.motionSensors, c.backdropFiles, mesh = c.mesh, diagnoses = c.diagnosisDao) }
    initializer { MeshViewModel(c.mesh) }
    initializer { ExportViewModel(c.exports, c.diagnosisDao) }
    initializer { DiagnoseViewModel(c.scanRepository, c.diagnosisDao, c.gatewayProbe) }
    initializer { ShareViewModel(c.cloudController, c.surveyRepository) }
    initializer { SharedSurveyViewModel(c.cloud) }
    initializer { UiModeViewModel(c.uiSettings) }
    initializer { DroneViewModel(c.scanRepository) }
    initializer { SettingsViewModel(c.scanRepository, c.cloudController) }
}
