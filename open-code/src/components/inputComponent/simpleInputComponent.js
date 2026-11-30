import React, {useContext, useState} from "react";
import styles from "./inputComponent.module.css"
import BlackText from "../fonts/blackText";
import {ThemeContext} from "../../App";
import {colors} from "../../utils/color";
import {MenuItem, Select} from "@mui/material";

/**
 * Simple Input Component :: input field
 * @param props
 * @returns {JSX.Element}
 * @constructor
 */
export default function SimpleInputComponent(props) {
    const {
        inputTitle,
        extraStyle,
        inputType,
        onDataChange,
        extraMargin,
        placeHolder,
        divStyle,
        headStyle,
        value,
        extraInputStyle,
        inlineStyle,
        modelExtension,
        modelData,
        modelClassDropdown, setModelClassDropdown,
        disabled, selectedValue,
        // Model input size is read from the model file and only shown here.
        widthValue, heightValue,
        OpenNewProjectHandle = () => {
        }
    } = props
    const [inputValue, setInputValue] = useState(value ? value : '');
    const theme = useContext(ThemeContext);
    const date = new Date()
    let currentDate = `${date.getFullYear()}-${(date.getMonth() + 1).toString().padStart(2, "0")}-${date.getDate().toString().padStart(2, "0")}`;
    const [inputDOBValue, setInputDOBValue] = useState(value ? value : currentDate);
    const disabledTextColor = theme.theme === "dark" ? "#BDBDBD" : "#757575";

    //name change event handling
    function handleChange(e) {
        setInputValue(e.target.value);
        onDataChange(e.target.value);
    }

    //DOB change event handling
    function handleDOBValueChange(e) {
        setInputDOBValue(e.target.value);
        onDataChange(e.target.value);
    }

    function onModelClassChange(e) {
        setModelClassDropdown(e.target.value);
    }

    return (
        <div className={styles.mainDiv + " " + extraStyle}>
            <BlackText text={inputTitle} extraStyle={headStyle} divStyle={divStyle}/>
            {inputType === "text" ?
                <div className={styles.inputBorder + " " + extraMargin} style={inlineStyle}>
                    <input type={"text"}
                           name={"inputBox"}
                           placeholder={placeHolder}
                           onKeyDown={(e) => {
                               if (e.keyCode === 13) {
                                   OpenNewProjectHandle()
                               }
                           }}
                           className={styles.inputSection + " " + extraInputStyle}
                           value={inputValue} onChange={handleChange}
                           style={{color: theme.theme === "dark" ? colors.whiteFont : colors.blackFont}}
                    />
                    {modelExtension &&
                        <div style={{color: theme.theme === "dark" ? colors.whiteFont : colors.blackFont}}
                             className={styles.extensionName + " " + extraInputStyle}>.tflite
                        </div>}
                </div>
                :
                inputType === "date" ?
                    <div className={styles.inputBorder}>
                        <input type="date" name="date"
                               min="1920-01-01"
                               value={inputDOBValue}
                               max={currentDate}
                               onChange={handleDOBValueChange}
                               className={styles.inputSection + " " + extraInputStyle}
                               style={{color: theme.theme === "dark" ? colors.whiteFont : colors.blackFont}}

                        />
                    </div>
                    :
                    inputType === "email" ?
                        <div className={styles.inputBorder} style={inlineStyle}>
                            <input disabled={true} className={styles.inputSection + " " + extraInputStyle}
                                   value={props.value}/>
                        </div>
                        :
                        inputType === "dropdown" ?
                            <div className={styles.inputBorder} style={{height: "50%"}}>
                                <Select
                                    labelId="model-type"
                                    id="model-type"
                                    className={extraInputStyle}
                                    value={selectedValue ?? modelClassDropdown}
                                    disabled={disabled}
                                    onChange={onModelClassChange}
                                    sx={{
                                        backgroundColor: theme.theme === "dark" ? "#414141" : colors.whiteBackground,
                                        fontFamily: "Gilroy-Regular, sans-serif",
                                        fontSize: "18px",
                                        borderRadius: "6px",
                                        width: "100%",
                                        height: "100%",
                                        color: theme.theme === "dark" ? colors.whiteFont : colors.blackFont,
                                        '& .MuiOutlinedInput-notchedOutline': {border: 'none'},
                                        '& .MuiSelect-select.Mui-disabled': {WebkitTextFillColor: disabledTextColor},
                                    }}
                                    MenuProps={{
                                        PaperProps: {
                                            style: {backgroundColor: theme.theme === "dark" ? "#414141" : colors.whiteBackground}
                                        }
                                    }}
                                >{
                                    (modelData).map((item) => (
                                        <MenuItem
                                            style={theme.theme === "dark" ? {
                                                color: colors.whiteFont,
                                                backgroundColor: "#414141",
                                            } : {
                                                color: colors.blackFont,
                                                backgroundColor: colors.whiteBackground,
                                            }}
                                            value={item}
                                            key={item}
                                            className={extraInputStyle}>{item}</MenuItem>
                                    ))
                                }
                                </Select>
                            </div>
                            :
                            inputType === "dimensions" ?
                                <div style={{display: "flex", height: "70%"}}>
                                    <div className={styles.inputBorder + " " + extraMargin}>
                                        <input type={"number"}
                                               name={"inputBox"}
                                               placeholder={placeHolder}
                                               className={styles.inputSection + " " + extraInputStyle}
                                               value={widthValue ?? ""} disabled
                                               style={{height: "100%", paddingLeft: "20%", WebkitTextFillColor: disabledTextColor}}
                                        />
                                    </div>
                                    <div style={{
                                        padding: "10% 10%",
                                        color: theme.theme === "dark" ? colors.whiteFont : colors.blackFont
                                    }}>×
                                    </div>
                                    <div className={styles.inputBorder + " " + extraMargin}>
                                        <input type={"number"}
                                               name={"inputBox"}
                                               placeholder={placeHolder}
                                               className={styles.inputSection + " " + extraInputStyle}
                                               value={heightValue ?? ""} disabled
                                               style={{height: "100%", paddingLeft: "20%", WebkitTextFillColor: disabledTextColor}}
                                        />
                                    </div>
                                </div>
                                :
                                <div className={styles.inputBorder}>
                                    <input className={styles.inputSection + " " + extraInputStyle}/>
                                </div>


            }
        </div>
    )
}
